package com.example.data.firestore

import android.content.Context
import android.util.Log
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
import com.example.data.model.Expense
import com.example.data.model.KhataRequest
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.Offer
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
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
import com.example.util.StockTransferEngine
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.WriteBatch
import java.util.concurrent.ConcurrentHashMap
import com.example.util.BatchPayloadItem
import com.example.util.CloudServerDiagnostics
import com.example.util.FirestoreReadTelemetry
import com.example.util.ListenerRestartReason
import com.example.util.QuotaBudgetEngine
import com.example.util.QuotaCircuitBreaker
import com.example.util.QuotaResetCalculator
import com.example.util.TransferBatchPolicy
import com.example.util.TransferCloudBatchCheckpoint
import com.example.util.TransferCloudProgress
import com.example.util.TransferCloudUploadReport
import com.example.util.getCountTracked
import com.example.util.getDocumentTracked
import com.example.util.getQueryTracked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackfillResult(
    val totalEntries: Int,
    val customersProcessed: Int,
    val batchesCommitted: Int
)

data class CloudBackupSnapshotInfo(
    val id: String,
    val storeName: String,
    val accountEmail: String,
    val folderName: String,
    val createdAt: Long,
    val sizeBytes: Long,
    val payloadJson: String
)

data class RemoteSnapshot<T>(
    val data: T,
    val isFromCache: Boolean
)

data class SalesStreamSnapshot(
    val activeSales: List<Sale>,
    val embeddedItems: List<SaleItem>,
    val removedSaleIds: Set<String> = emptySet(),
    val softDeletedSaleIds: Set<String> = emptySet()
)

data class PurchasesStreamSnapshot(
    val activePurchases: List<Purchase>,
    val embeddedItems: List<PurchaseItem>
)

data class IncrementalPurchasesBatch(
    val activePurchases: List<Purchase>,
    val embeddedItems: List<PurchaseItem>,
    val maxUpdatedAtMs: Long = 0L,
    val observedUpdatedAtMs: List<Long> = emptyList()
)

data class IncrementalSaleReturnsBatch(
    val activeReturns: List<SaleReturn>,
    val embeddedItems: List<ReturnItem>,
    val maxUpdatedAtMs: Long = 0L,
    val observedUpdatedAtMs: List<Long> = emptyList()
)

data class IncrementalDocBatch<T>(
    val active: List<T>,
    val deletedIds: Set<String> = emptySet(),
    val maxUpdatedAtMs: Long = 0L,
    val observedUpdatedAtMs: List<Long> = emptyList()
)

data class IncrementalSalesBatch(
    val activeSales: List<Sale>,
    val embeddedItems: List<SaleItem>,
    val removedSaleIds: Set<String> = emptySet(),
    val softDeletedSaleIds: Set<String> = emptySet(),
    val maxUpdatedAtMs: Long = 0L,
    val observedUpdatedAtMs: List<Long> = emptyList()
)

data class PaginatedSalesPullResult(
    val sales: List<Sale>,
    val items: List<SaleItem>,
    val observedUpdatedAtMs: List<Long> = emptyList(),
    val isComplete: Boolean = true,
    val pagesFetched: Int = 0
)

data class StoreSettingsProfile(
    val storeName: String = "",
    val storeNameBn: String = "",
    val address: String = "",
    val phone: String = "",
    val upiVpa: String = "",
    val dataWipeEpoch: Long = 0L,
    val dataWipeId: String = "",
    val isFromCache: Boolean = false,
    val productCategories: List<String> = emptyList(),
    val categoriesCustomized: Boolean = false,
    val hasCategoriesMetadata: Boolean = false,
    val paymentModes: List<com.example.data.model.PaymentModeOption> = com.example.data.model.PaymentModeRegistry.BUILT_IN_MODES,
    val paymentModeBehaviorHistory: Map<String, String> = emptyMap(),
    val hasPaymentModesMetadata: Boolean = false,
    val deliveryChargeEnabled: Boolean? = null,
    val deliveryChargePaise: Long? = null,
    val freeDeliveryAbovePaise: Long? = null,
    val shop2Name: String = "",
    val shop2Phone: String = "",
    val hasShop2Metadata: Boolean = false,
    val reviewedOldSupplierRefundIds: Set<String> = emptySet(),
    val hasReviewedOldSupplierRefundsMetadata: Boolean = false,
    val defaultDbMigrationCompleted: Boolean = false,
    val defaultDbMigrationCompletedAtMs: Long = 0L,
    val isEmptyRemoteSnapshot: Boolean = false
)

data class WipeCloudDataResult(
    val totalDeletedDocs: Int,
    val collectionsCleared: Int,
    val deletedAtMs: Long,
    val wipeEpoch: Long = 0L,
    val wipeId: String = ""
)

data class PendingSyncPayload(
    val products: List<Product> = emptyList(),
    val catalogMirrorIds: Set<String> = emptySet(),
    val batches: List<ProductBatch> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val salesWithItems: List<Pair<Sale, List<SaleItem>>> = emptyList(),
    val heldBillsWithItems: List<Pair<Sale, List<SaleItem>>> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val ledgerMirrorDetailsByEntryId: Map<String, com.example.util.KhataMirrorDetails> = emptyMap(),
    val stockOuts: List<StockOutEntry> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val purchasesWithItems: List<Pair<Purchase, List<PurchaseItem>>> = emptyList(),
    val returnsWithItems: List<Pair<SaleReturn, List<ReturnItem>>> = emptyList(),
    val cashClosings: List<CashRegisterClosing> = emptyList(),
    val cashMovements: List<CashDrawerMovement> = emptyList(),
    val cashLedgers: List<CashLedgerEntry> = emptyList(),
    val rewardCoupons: List<RewardCoupon> = emptyList(),
    val loyaltyTransactions: List<LoyaltyTransaction> = emptyList(),
    val stockTransfers: List<StockTransfer> = emptyList(),
    val shop2Payments: List<Shop2Payment> = emptyList(),
    val shop2Shortages: List<Shop2ShortageItem> = emptyList(),
    val shop2Charges: List<Shop2Charge> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val employeeAttendances: List<EmployeeAttendance> = emptyList(),
    val employeeSalaryDues: List<EmployeeSalaryDue> = emptyList(),
    val employeeSalaryPayments: List<EmployeeSalaryPayment> = emptyList(),
    val employeeAdvances: List<EmployeeAdvance> = emptyList()
) {
    val totalPendingEntities: Int
        get() = products.size + batches.size + customers.size + salesWithItems.size +
            heldBillsWithItems.size + expenses.size + ledgerEntries.size + stockOuts.size +
            suppliers.size + purchasesWithItems.size + returnsWithItems.size +
            cashClosings.size + cashMovements.size + cashLedgers.size + rewardCoupons.size + loyaltyTransactions.size +
            stockTransfers.size + shop2Payments.size + shop2Shortages.size + shop2Charges.size +
            employees.size + employeeAttendances.size + employeeSalaryDues.size +
            employeeSalaryPayments.size + employeeAdvances.size
}

data class CommittedPendingBatch(
    val productIds: Set<String> = emptySet(),
    val mirroredCatalogProductIds: Set<String> = emptySet(),
    val batchIds: Set<String> = emptySet(),
    val customerIds: Set<String> = emptySet(),
    val saleIds: Set<String> = emptySet(),
    val heldBillIds: Set<String> = emptySet(),
    val expenseIds: Set<String> = emptySet(),
    val ledgerIds: Set<String> = emptySet(),
    val stockOutIds: Set<String> = emptySet(),
    val supplierIds: Set<String> = emptySet(),
    val purchaseIds: Set<String> = emptySet(),
    val returnIds: Set<String> = emptySet(),
    val cashClosingIds: Set<String> = emptySet(),
    val cashMovementIds: Set<String> = emptySet(),
    val cashLedgerIds: Set<String> = emptySet(),
    val rewardCouponIds: Set<String> = emptySet(),
    val loyaltyTransactionIds: Set<String> = emptySet(),
    val stockTransferIds: Set<String> = emptySet(),
    val shop2PaymentIds: Set<String> = emptySet(),
    val shop2ShortageIds: Set<String> = emptySet(),
    val shop2ChargeIds: Set<String> = emptySet(),
    val employeeIds: Set<String> = emptySet(),
    val employeeAttendanceIds: Set<String> = emptySet(),
    val employeeSalaryDueIds: Set<String> = emptySet(),
    val employeeSalaryPaymentIds: Set<String> = emptySet(),
    val employeeAdvanceIds: Set<String> = emptySet(),
    val writeOpsCount: Int = 0,
    val committedCashBalances: CashBalancesEntity? = null
)

data class PendingBatchSyncResult(
    val committedWrites: Int = 0,
    val committedEntities: Int = 0,
    val remainingEntitiesEstimate: Int = 0,
    val budgetReached: Boolean = false,
    val quotaExceeded: Boolean = false,
    val failed: Boolean = false,
    val errorMessage: String? = null
)

data class DefaultDbPreflightResult(
    val passed: Boolean,
    val isBillingRequired: Boolean,
    val databaseId: String,
    val errorCode: String = "",
    val rawMessage: String = "",
    val testedAtMs: Long = System.currentTimeMillis()
) {
    companion object {
        fun isBillingErrorMessage(code: String?, message: String?): Boolean {
            val combined = "${code.orEmpty()} ${message.orEmpty()}".lowercase(Locale.US)
            if (combined.isBlank()) return false
            return combined.contains("billing") ||
                combined.contains("upgrade to blaze") ||
                combined.contains("blaze plan") ||
                combined.contains("cloud billing") ||
                combined.contains("payment method") ||
                combined.contains("project is not linked to a billing") ||
                combined.contains("requires a paid") ||
                combined.contains("delinquent")
        }
    }
}

sealed interface HeldBillClaimResult {
    data class Claimed(val sale: Sale, val items: List<SaleItem>) : HeldBillClaimResult
    data object AlreadyResumed : HeldBillClaimResult
    data class Failed(val errorMessage: String, val error: Throwable? = null) : HeldBillClaimResult
}

class FirestoreManager private constructor(private val appContext: Context) {

    private val snapshotExecutor = java.util.concurrent.Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "kmvs-firestore-snapshot").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    private val db: FirebaseFirestore?
        get() = if (isInitialized && hasAuthenticatedUser) FirestoreProvider.getDatabase(appContext) else null

    private val hasAuthenticatedUser: Boolean
        get() = try {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
        } catch (_: Exception) {
            false
        }

    val isInitialized: Boolean
        get() = try {
            FirebaseApp.getApps(appContext).isNotEmpty()
        } catch (e: Exception) {
            false
        }

    @Volatile
    var lastSeenRemoteWipeEpoch: Long = 0L
        private set

    private var onQuotaTrippedCallback: (() -> Unit)? = null

    fun setOnQuotaTrippedCallback(callback: (() -> Unit)?) {
        onQuotaTrippedCallback = callback
    }

    // In-memory index of APPROVED online customer uids per internal Khata customerId.
    // Populated by streamApprovedCustomerAccounts() (MetadataChanges.EXCLUDE) so ledger
    // mirror writes execute ONLY for linked customers with zero extra Firestore reads.
    private val approvedUidsByCustomerId = ConcurrentHashMap<String, Set<String>>()

    fun updateApprovedCustomerAccountLinks(links: List<CustomerAccountLink>) {
        val grouped = links
            .filter { it.isApproved && it.uid.isNotBlank() && it.linkedCustomerId.isNotBlank() }
            .groupBy({ it.linkedCustomerId.trim() }, { it.uid.trim() })
            .mapValues { (_, uids) -> uids.toSet() }
        approvedUidsByCustomerId.clear()
        approvedUidsByCustomerId.putAll(grouped)
    }

    fun clearApprovedCustomerAccountLinks() {
        approvedUidsByCustomerId.clear()
    }

    private fun getLinkedUidsForCustomer(customerId: String): Set<String> {
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return emptySet()
        return approvedUidsByCustomerId[cleanId].orEmpty()
    }

    private fun buildPrivateKhataSummaryMap(customer: Customer): Map<String, Any> {
        return com.example.util.KhataLinkHelper.sanitizePrivateKhataSummaryMap(
            customer = customer,
            updatedAtValue = FieldValue.serverTimestamp()
        )
    }

    fun linkedKhataUidCount(customerId: String): Int =
        getLinkedUidsForCustomer(customerId).size

    private fun buildPublicLedgerEntryMap(
        entry: LedgerEntry,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ): Map<String, Any?> {
        val base = ledgerEntryToMap(entry).toMutableMap()
        if (entry.partyType.isBlank()) {
            base["partyType"] = "CUSTOMER"
        }
        val extra = mirrorDetails?.takeIf { it.hasAnyDetail }?.toFirestoreFieldsMap().orEmpty()
        if (extra.isNotEmpty()) {
            base.putAll(extra)
        }
        return base
    }

    private fun buildPrivateKhataEntryPair(
        entry: LedgerEntry,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ): Pair<String, Map<String, Any>> {
        return com.example.util.KhataLinkHelper.sanitizePrivateKhataEntryMap(
            entry = entry,
            mirrorDetails = mirrorDetails,
            updatedAtValue = FieldValue.serverTimestamp()
        )
    }

    private fun appendPrivateKhataSummaryToBatch(
        firestore: FirebaseFirestore,
        batch: WriteBatch,
        customer: Customer?
    ) {
        if (customer == null) return
        val uids = getLinkedUidsForCustomer(customer.id)
        if (uids.isEmpty()) return
        val summaryMap = buildPrivateKhataSummaryMap(customer)
        for (uid in uids) {
            batch.set(
                firestore.collection("khata_accounts").document(uid),
                summaryMap,
                SetOptions.merge()
            )
        }
    }

    private fun appendPrivateKhataEntryToBatch(
        firestore: FirebaseFirestore,
        batch: WriteBatch,
        entry: LedgerEntry,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ) {
        if (!com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) return
        val uids = getLinkedUidsForCustomer(entry.partyId)
        if (uids.isEmpty()) return
        val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(entry, mirrorDetails)
        for (uid in uids) {
            batch.set(
                firestore.collection("khata_accounts")
                    .document(uid)
                    .collection("entries")
                    .document(safeEntryId),
                entryMap,
                SetOptions.merge()
            )
        }
    }

    private fun appendPrivateKhataEntryDeleteToBatch(
        firestore: FirebaseFirestore,
        batch: WriteBatch,
        customerId: String,
        entryId: String
    ) {
        val uids = getLinkedUidsForCustomer(customerId)
        if (uids.isEmpty()) return
        val safeEntryId = com.example.util.KhataLinkHelper.sanitizeFirestoreDocId(entryId)
        for (uid in uids) {
            batch.delete(
                firestore.collection("khata_accounts")
                    .document(uid)
                    .collection("entries")
                    .document(safeEntryId)
            )
        }
    }

    private fun handleListenerError(tag: String, error: FirebaseFirestoreException): Boolean {
        if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(error)) {
            Log.w(TAG, "$tag snapshot hit daily quota limit; tripping circuit breaker.")
            QuotaCircuitBreaker.tripOnQuotaError(appContext, error.message)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(error)
            DataSyncManager.recordError(friendly.messageEn, error.stackTraceToString(), error)
            onQuotaTrippedCallback?.invoke()
            return true
        }
        return false
    }

    private fun recordStreamSnapshot(
        listenerName: String,
        snapshot: QuerySnapshot?,
        hasReceivedServerSnapshot: Boolean
    ): Boolean {
        if (snapshot == null) return hasReceivedServerSnapshot
        val fromCache = snapshot.metadata.isFromCache
        val isInitialServer = !fromCache && !hasReceivedServerSnapshot
        FirestoreReadTelemetry.recordListenerSnapshot(
            context = appContext,
            listenerName = listenerName,
            docCount = snapshot.documents.size,
            changeCount = snapshot.documentChanges.size,
            isInitialServerSnapshot = isInitialServer,
            isFromCache = fromCache
        )
        return hasReceivedServerSnapshot || !fromCache
    }

    // Snapshot listeners flow for Products
    fun streamProducts(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Product>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            DataSyncManager.recordError("Firestore not initialized", "Missing google-services.json")
            close()
            return@callbackFlow
        }

        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "products", restartReason)
        val registration: ListenerRegistration = firestore.collection("products")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Products snapshot error", error)
                    if (handleListenerError("Products", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Products snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "products",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("products", snapshot, hasServerSnapshot)
                    val products = snapshot.documents.mapNotNull { doc ->
                        docToProduct(doc)
                    }
                    val fromCache = snapshot.metadata.isFromCache
                    trySend(RemoteSnapshot(products, fromCache))
                    if (fromCache) {
                        DataSyncManager.recordCacheOnly("Showing ${products.size} cached products (connecting to cloud...)")
                    } else {
                        DataSyncManager.recordSuccess("Synced ${products.size} products from Firestore")
                    }
                }
            }

        awaitClose { registration.remove() }
    }

    private fun recordProductServerClockFromDocs(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        if (isFromCache || docs.isEmpty()) return
        val localNow = System.currentTimeMillis()
        var latestServerTimeMs = 0L
        for (doc in docs) {
            val serverTs = runCatching { doc.getTimestamp("serverUpdatedAt")?.toDate()?.time }.getOrNull()
                ?: continue
            if (serverTs > latestServerTimeMs) {
                latestServerTimeMs = serverTs
            }
        }
        if (latestServerTimeMs >= com.example.data.sync.CloudClockSyncHelper.MIN_VALID_EPOCH_MS) {
            com.example.data.sync.CloudClockSyncHelper.recordServerTimeObservation(
                serverTimeMs = latestServerTimeMs,
                localObservedAtMs = localNow
            )
        }
    }

    /**
     * Ensures [CloudClockSyncHelper] has at least one server timestamp observation this session.
     * Uses `config/sync_clock_probe` only when uncalibrated (or when [forceProbe] is true).
     */
    suspend fun ensureServerClockCalibrated(forceProbe: Boolean = false): Long {
        if (!forceProbe && com.example.data.sync.CloudClockSyncHelper.hasServerCalibration()) {
            return com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
        }
        val firestore = db ?: return com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
        runCatching {
            withTimeout(6_000L) {
                ensureNetworkEnabled()
                val probeRef = firestore.collection("config").document("sync_clock_probe")
                probeRef.set(
                    mapOf("serverAt" to FieldValue.serverTimestamp()),
                    SetOptions.merge()
                ).await()
                val beforeReadMs = System.currentTimeMillis()
                val snap = probeRef.getDocumentTracked(appContext, "config/sync_clock_probe", Source.SERVER)
                val afterReadMs = System.currentTimeMillis()
                val serverAtMs = snap.getTimestamp("serverAt")?.toDate()?.time
                if (serverAtMs != null) {
                    val midpointLocalMs = (beforeReadMs + afterReadMs) / 2L
                    com.example.data.sync.CloudClockSyncHelper.recordServerTimeObservation(
                        serverTimeMs = serverAtMs,
                        localObservedAtMs = midpointLocalMs
                    )
                }
            }
        }
        return com.example.data.sync.CloudClockSyncHelper.calibratedServerNowMs()
    }

    suspend fun fetchProductsInitialSeed(): Result<IncrementalDocBatch<Product>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("products")
                .getQueryTracked(appContext, "products", Source.SERVER)
            recordProductServerClockFromDocs(snap.documents, isFromCache = false)
            val active = mutableListOf<Product>()
            val deletedIds = linkedSetOf<String>()
            val observedUpdatedAtMs = ArrayList<Long>(snap.documents.size)
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val prod = docToProduct(doc) ?: continue
                if (prod.isDeleted) {
                    deletedIds.add(prod.id)
                } else {
                    active.add(prod)
                }
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchProductsInitialSeed failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    fun streamProductsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Product>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            DataSyncManager.recordError("Firestore not initialized", "Missing google-services.json")
            close()
            return@callbackFlow
        }

        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "products", restartReason)
        val query = firestore.collection("products")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
        val registration: ListenerRegistration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Products incremental snapshot error", error)
                    if (handleListenerError("Products", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Products incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "products",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("products", snapshot, hasServerSnapshot)
                    val fromCache = snapshot.metadata.isFromCache
                    recordProductServerClockFromDocs(snapshot.documents, isFromCache = fromCache)
                    val active = mutableListOf<Product>()
                    val deletedIds = linkedSetOf<String>()
                    val observedUpdatedAtMs = ArrayList<Long>(snapshot.documents.size)
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val prod = docToProduct(doc) ?: continue
                        if (prod.isDeleted) {
                            deletedIds.add(prod.id)
                        } else {
                            active.add(prod)
                        }
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(
                                active = active,
                                deletedIds = deletedIds,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            fromCache
                        )
                    )
                    if (!fromCache && !com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(appContext)) {
                        DataSyncManager.recordSuccess("Synced ${active.size} updated products from Firestore")
                    }
                }
            }

        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Customers
    fun streamCustomers(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Customer>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "customers", restartReason)
        val registration = firestore.collection("customers")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Customers snapshot error", error)
                    if (handleListenerError("Customers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Customers snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "customers",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("customers", snapshot, hasServerSnapshot)
                    val customers = snapshot.documents.mapNotNull { docToCustomer(it) }
                    val fromCache = snapshot.metadata.isFromCache
                    trySend(RemoteSnapshot(customers, fromCache))
                    if (!fromCache) {
                        DataSyncManager.recordSuccess("Synced ${customers.size} customers from Firestore")
                    }
                }
            }

        awaitClose { registration.remove() }
    }

    suspend fun fetchCustomersInitialSeed(): Result<IncrementalDocBatch<Customer>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("customers")
                .getQueryTracked(appContext, "customers", Source.SERVER)
            val active = mutableListOf<Customer>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            val observedUpdatedAtMs = mutableListOf<Long>()
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val cust = docToCustomer(doc) ?: continue
                if (cust.isDeleted) {
                    deletedIds.add(cust.id)
                } else {
                    active.add(cust)
                }
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchCustomersInitialSeed failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    fun streamCustomersIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Customer>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "customers", restartReason)
        val query = firestore.collection("customers")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Customers incremental snapshot error", error)
                    if (handleListenerError("Customers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Customers incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "customers",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("customers", snapshot, hasServerSnapshot)
                    val active = mutableListOf<Customer>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    val observedUpdatedAtMs = mutableListOf<Long>()
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val cust = docToCustomer(doc) ?: continue
                        if (cust.isDeleted) {
                            deletedIds.add(cust.id)
                        } else {
                            active.add(cust)
                        }
                    }
                    val fromCache = snapshot.metadata.isFromCache
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(
                                active = active,
                                deletedIds = deletedIds,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            fromCache
                        )
                    )
                    if (!fromCache && !com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(appContext)) {
                        DataSyncManager.recordSuccess("Synced ${active.size} updated customers from Firestore")
                    }
                }
            }

        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Suppliers
    fun streamSuppliers(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Supplier>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "suppliers", restartReason)
        val registration = firestore.collection("suppliers")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Suppliers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Suppliers snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "suppliers",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("suppliers", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToSupplier(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchSuppliersInitialSeed(): Result<IncrementalDocBatch<Supplier>> =
        fetchCollectionDeltaBatch(
            collectionName = "suppliers",
            afterUpdatedAtMs = null,
            mapper = ::docToSupplier
        )

    fun streamSuppliersIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Supplier>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "suppliers", restartReason)
        val registration = firestore.collection("suppliers")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Suppliers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Suppliers incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "suppliers",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("suppliers", snapshot, hasServerSnapshot)
                    val active = mutableListOf<Supplier>()
                    val observedUpdatedAtMs = ArrayList<Long>(snapshot.documents.size)
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        docToSupplier(doc)?.let { active.add(it) }
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(
                                active = active,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Purchases (optionally bounded to recent window to save Spark read quota)
    fun streamPurchases(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Purchase>>> = callbackFlow {
        streamPurchasesWithItems(
            sinceMillis = sinceMillis,
            restartReason = restartReason
        ).collect { snap ->
            trySend(RemoteSnapshot(snap.data.activePurchases, snap.isFromCache))
        }
        awaitClose {}
    }

    // Snapshot listeners flow for Purchases including embedded items array (zero extra Firestore reads)
    fun streamPurchasesWithItems(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<PurchasesStreamSnapshot>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("purchases")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "purchases", restartReason)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Purchases", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Purchases snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "purchases",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("purchases", snapshot, hasServerSnapshot)
                    val purchasesList = mutableListOf<Purchase>()
                    val embeddedItems = mutableListOf<PurchaseItem>()
                    for (doc in snapshot.documents) {
                        val purchase = docToPurchase(doc) ?: continue
                        purchasesList.add(purchase)
                        embeddedItems.addAll(
                            FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purchase.id)
                        )
                    }
                    trySend(
                        RemoteSnapshot(
                            PurchasesStreamSnapshot(
                                activePurchases = purchasesList,
                                embeddedItems = embeddedItems
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    /**
     * Real-time incremental listener for supplier purchases (including embedded line items)
     * scoped to documents updated after [afterUpdatedAtMs] to minimize Firestore read quota.
     */
    fun streamPurchasesWithItemsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalPurchasesBatch>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "purchases", restartReason)
        val query = firestore.collection("purchases")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Purchases", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Purchases incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "purchases",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("purchases", snapshot, hasServerSnapshot)
                    val purchasesList = mutableListOf<Purchase>()
                    val embeddedItems = mutableListOf<PurchaseItem>()
                    val observedUpdatedAtMs = ArrayList<Long>(snapshot.documents.size)
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val purchase = docToPurchase(doc) ?: continue
                        purchasesList.add(purchase)
                        embeddedItems.addAll(
                            FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purchase.id)
                        )
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalPurchasesBatch(
                                activePurchases = purchasesList,
                                embeddedItems = embeddedItems,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    /**
     * Fetches specific supplier purchase bills (and their embedded line items) directly from
     * the server in small chunks without re-reading the entire purchases collection.
     */
    suspend fun fetchPurchasesWithItemsByIds(
        purchaseIds: List<String>
    ): Result<IncrementalPurchasesBatch> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanIds = purchaseIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) {
            return Result.success(IncrementalPurchasesBatch(emptyList(), emptyList()))
        }
        return try {
            ensureNetworkEnabled()
            val purchasesList = mutableListOf<Purchase>()
            val embeddedItems = mutableListOf<PurchaseItem>()
            val observedUpdatedAtMs = mutableListOf<Long>()
            var maxUpdatedAtMs = 0L
            for (chunk in cleanIds.chunked(10)) {
                val snap = firestore.collection("purchases")
                    .whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk)
                    .getQueryTracked(appContext, "purchases", Source.SERVER)
                for (doc in snap.documents) {
                    val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                    if (updatedAt > 0L) {
                        observedUpdatedAtMs.add(updatedAt)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                    }
                    val purchase = docToPurchase(doc) ?: continue
                    purchasesList.add(purchase)
                    embeddedItems.addAll(
                        FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purchase.id)
                    )
                }
            }
            Result.success(
                IncrementalPurchasesBatch(
                    activePurchases = purchasesList,
                    embeddedItems = embeddedItems,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    // Snapshot listeners flow for Sales (including embedded items array; bounded to recent window when sinceMillis != null)
    fun streamSalesWithItems(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<SalesStreamSnapshot>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("sales")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sales", restartReason)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Sales", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Sales snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "sales",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("sales", snapshot, hasServerSnapshot)
                    val removedSaleIds = linkedSetOf<String>()
                    for (change in snapshot.documentChanges) {
                        if (change.type == DocumentChange.Type.REMOVED) {
                            val removedId = change.document.id.trim()
                            if (removedId.isNotBlank()) removedSaleIds.add(removedId)
                        }
                    }
                    val salesList = mutableListOf<Sale>()
                    val embeddedItems = mutableListOf<SaleItem>()
                    val softDeletedSaleIds = linkedSetOf<String>()
                    for (doc in snapshot.documents) {
                        docToSale(doc)?.let { sale ->
                            if (sale.isDeleted) {
                                softDeletedSaleIds.add(sale.id)
                            } else {
                                salesList.add(sale)
                                embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                            }
                        }
                    }
                    trySend(
                        RemoteSnapshot(
                            SalesStreamSnapshot(
                                activeSales = salesList,
                                embeddedItems = embeddedItems,
                                removedSaleIds = removedSaleIds,
                                softDeletedSaleIds = softDeletedSaleIds
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchSalesWithItemsInitialSeed(sinceDatetimeMs: Long): Result<IncrementalSalesBatch> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("sales")
                .whereGreaterThanOrEqualTo("datetime", sinceDatetimeMs)
                .getQueryTracked(appContext, "sales", Source.SERVER)
            val activeSales = mutableListOf<Sale>()
            val embeddedItems = mutableListOf<SaleItem>()
            val softDeletedSaleIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            val observedUpdatedAtMs = mutableListOf<Long>()
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                docToSale(doc)?.let { sale ->
                    if (sale.isDeleted) {
                        softDeletedSaleIds.add(sale.id)
                    } else {
                        activeSales.add(sale)
                        embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                    }
                }
            }
            val saleIdsWithEmbedded = embeddedItems.map { it.saleId }.toSet()
            val missingSaleIds = activeSales.map { it.id }.filter { it !in saleIdsWithEmbedded }
            val allItems = if (missingSaleIds.isNotEmpty()) {
                val extraItems = fetchSaleItemsForSaleIds(missingSaleIds).getOrDefault(emptyList())
                val seenIds = embeddedItems.map { it.id }.toMutableSet()
                val combined = embeddedItems.toMutableList()
                for (item in extraItems) {
                    if (seenIds.add(item.id)) combined.add(item)
                }
                combined
            } else {
                embeddedItems
            }
            Result.success(
                IncrementalSalesBatch(
                    activeSales = activeSales,
                    embeddedItems = allItems,
                    removedSaleIds = emptySet(),
                    softDeletedSaleIds = softDeletedSaleIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchSalesWithItemsInitialSeed failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    fun streamSalesWithItemsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalSalesBatch>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sales", restartReason)
        val query = firestore.collection("sales")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Sales", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Sales incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "sales",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("sales", snapshot, hasServerSnapshot)
                    val removedSaleIds = linkedSetOf<String>()
                    for (change in snapshot.documentChanges) {
                        if (change.type == DocumentChange.Type.REMOVED) {
                            val removedId = change.document.id.trim()
                            if (removedId.isNotBlank()) removedSaleIds.add(removedId)
                        }
                    }
                    val salesList = mutableListOf<Sale>()
                    val embeddedItems = mutableListOf<SaleItem>()
                    val softDeletedSaleIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    val observedUpdatedAtMs = mutableListOf<Long>()
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        docToSale(doc)?.let { sale ->
                            if (sale.isDeleted) {
                                softDeletedSaleIds.add(sale.id)
                            } else {
                                salesList.add(sale)
                                embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                            }
                        }
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalSalesBatch(
                                activeSales = salesList,
                                embeddedItems = embeddedItems,
                                removedSaleIds = removedSaleIds,
                                softDeletedSaleIds = softDeletedSaleIds,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listener flow for Held Bills (live across devices with MetadataChanges.EXCLUDE)
    fun streamHeldBillsWithItems(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Pair<Sale, List<SaleItem>>>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "held_bills", restartReason)
        val registration = firestore.collection("held_bills")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("HeldBills", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Held bills snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "held_bills",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("held_bills", snapshot, hasServerSnapshot)
                    val heldList = snapshot.documents.mapNotNull { doc ->
                        FirestoreDocMappers.docToHeldBillWithItems(doc)?.let { (sale, items) ->
                            sale.copy(needsSync = false) to items
                        }
                    }
                    trySend(RemoteSnapshot(heldList, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sales
    fun streamSales(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<Sale>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sales", restartReason)
        val registration = firestore.collection("sales")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Sales snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "sales",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("sales", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToSale(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sale Items
    fun streamSaleItems(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<SaleItem>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sale_items", restartReason)
        val registration = firestore.collection("sale_items")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Sale items snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "sale_items",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("sale_items", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToSaleItem(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Expenses
    fun streamExpenses(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<Expense>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "expenses", restartReason)
        val registration = firestore.collection("expenses")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Expenses", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Expenses snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "expenses",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("expenses", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToExpense(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Stock-Out Movements (optionally bounded to recent window)
    fun streamStockOuts(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<StockOutEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("stock_out_entries")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "stock_out_entries", restartReason)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("StockOuts", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Stock-out snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "stock_out_entries",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("stock_out_entries", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToStockOut(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Ledger Entries (optionally bounded to recent window)
    fun streamLedgerEntries(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<LedgerEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("ledger_entries")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "ledger_entries", restartReason)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Ledger", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Ledger entries snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "ledger_entries",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("ledger_entries", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToLedgerEntry(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchLedgerEntriesInitialSeed(): Result<IncrementalDocBatch<LedgerEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("ledger_entries")
                .getQueryTracked(appContext, "ledger_entries", Source.SERVER)
            val active = mutableListOf<LedgerEntry>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            val observedUpdatedAtMs = mutableListOf<Long>()
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val entry = docToLedgerEntry(doc) ?: continue
                if (entry.isDeleted) {
                    deletedIds.add(entry.id)
                } else {
                    active.add(entry)
                }
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchLedgerEntriesInitialSeed failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    fun streamLedgerEntriesIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<LedgerEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "ledger_entries", restartReason)
        val query = firestore.collection("ledger_entries")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
        val registration = query
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Ledger", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Ledger entries incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "ledger_entries",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("ledger_entries", snapshot, hasServerSnapshot)
                    val active = mutableListOf<LedgerEntry>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    val observedUpdatedAtMs = mutableListOf<Long>()
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val entry = docToLedgerEntry(doc) ?: continue
                        if (entry.isDeleted) {
                            deletedIds.add(entry.id)
                        } else {
                            active.add(entry)
                        }
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(
                                active = active,
                                deletedIds = deletedIds,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Product Batches
    fun streamBatches(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<ProductBatch>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "product_batches", restartReason)
        val registration = firestore.collection("product_batches")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Batches", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Batches snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "product_batches",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("product_batches", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToBatch(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchBatchesInitialSeed(): Result<IncrementalDocBatch<ProductBatch>> =
        fetchCollectionDeltaBatch(
            collectionName = "product_batches",
            afterUpdatedAtMs = null,
            mapper = ::docToBatch
        )

    fun streamBatchesIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<ProductBatch>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "product_batches", restartReason)
        val registration = firestore.collection("product_batches")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Batches", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Batches incremental snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "product_batches",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("product_batches", snapshot, hasServerSnapshot)
                    val active = mutableListOf<ProductBatch>()
                    val observedUpdatedAtMs = ArrayList<Long>(snapshot.documents.size)
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        docToBatch(doc)?.let { active.add(it) }
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(
                                active = active,
                                maxUpdatedAtMs = maxUpdatedAtMs,
                                observedUpdatedAtMs = observedUpdatedAtMs
                            ),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Payment Claims across customers/{id}/payment_claims
    fun streamPaymentClaims(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<PaymentClaim>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "payment_claims", restartReason)
        val registration = firestore.collectionGroup("payment_claims")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("PaymentClaims", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Payment claims snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "payment_claims",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("payment_claims", snapshot, hasServerSnapshot)
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToPaymentClaim(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listener for Online Khata access requests (MetadataChanges.EXCLUDE, no polling).
    // Streams all statuses in a single listener so pending, rejected, and revoked requests stay live.
    fun streamKhataRequests(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<KhataRequest>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "khata_requests", restartReason)
        val registration = firestore.collection("khata_requests")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("KhataRequests", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Khata requests snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "khata_requests",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("khata_requests", snapshot, hasServerSnapshot)
                    val requests = snapshot.documents
                        .mapNotNull { docToKhataRequest(it) }
                        .sortedByDescending { maxOf(it.reviewedAt, it.requestedAt) }
                    trySend(RemoteSnapshot(requests, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listener for APPROVED online customer accounts (MetadataChanges.EXCLUDE, no polling)
    fun streamApprovedCustomerAccounts(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<CustomerAccountLink>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "customer_accounts", restartReason)
        val registration = firestore.collection("customer_accounts")
            .whereEqualTo("khataStatus", KhataRequest.STATUS_APPROVED)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("ApprovedCustomerAccounts", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Customer accounts snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "customer_accounts",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("customer_accounts", snapshot, hasServerSnapshot)
                    val links = snapshot.documents.mapNotNull { docToCustomerAccountLink(it) }
                    updateApprovedCustomerAccountLinks(links)
                    trySend(RemoteSnapshot(links, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    private fun docToKhataRequest(doc: DocumentSnapshot): KhataRequest? {
        val data = doc.data ?: return null
        val uid = data["uid"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: doc.id
        return KhataRequest(
            uid = uid,
            name = data["name"]?.toString()?.trim().orEmpty().ifBlank { "Customer" },
            phone = data["phone"]?.toString()?.trim().orEmpty(),
            email = data["email"]?.toString()?.trim().orEmpty(),
            status = data["status"]?.toString()?.trim().orEmpty().ifBlank { KhataRequest.STATUS_PENDING },
            requestedAt = extractTimestampMillis(data["requestedAt"]) ?: 0L,
            reviewedAt = extractTimestampMillis(data["reviewedAt"]) ?: 0L,
            reviewedBy = data["reviewedBy"]?.toString()?.trim().orEmpty(),
            linkedCustomerId = data["linkedCustomerId"]?.toString()?.trim().orEmpty()
        )
    }

    private fun docToCustomerAccountLink(doc: DocumentSnapshot): CustomerAccountLink? {
        val data = doc.data ?: return null
        val linkedId = data["linkedCustomerId"]?.toString()?.trim().orEmpty()
        val status = data["khataStatus"]?.toString()?.trim().orEmpty()
        if (linkedId.isBlank()) return null
        return CustomerAccountLink(
            uid = doc.id,
            name = data["name"]?.toString()?.trim().orEmpty(),
            phone = data["phone"]?.toString()?.trim().orEmpty(),
            email = data["email"]?.toString()?.trim().orEmpty(),
            linkedCustomerId = linkedId,
            khataStatus = status,
            updatedAt = extractTimestampMillis(data["updatedAt"]) ?: 0L
        )
    }

    /**
     * Approves a customer's Khata request in two safe phases:
     * 1. Commits the core 3-document link (`khata_requests/{uid}`, `customer_accounts/{uid}`,
     *    and `khata_accounts/{uid}` summary) atomically.
     * 2. Backfills sanitized historical ledger entries into `khata_accounts/{uid}/entries/{entryId}`
     *    in batches, with per-entry fallback so no single legacy entry can roll back the approval.
     */
    suspend fun approveKhataRequestAndBackfill(
        request: KhataRequest,
        customer: Customer,
        customerLedgerEntries: List<LedgerEntry>,
        reviewedBy: String,
        mirrorDetailsByEntryId: Map<String, com.example.util.KhataMirrorDetails> = emptyMap()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val uid = request.uid.trim()
        val cleanCustomerId = customer.id.trim()
        if (uid.isBlank() || cleanCustomerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid UID or Customer ID"))
        }
        return try {
            val now = System.currentTimeMillis()
            val safeReviewer = reviewedBy.trim().take(200)
            val summaryMap = buildPrivateKhataSummaryMap(customer)

            // Phase 1: Core link & summary commit (3 docs, atomic)
            val coreBatch = firestore.batch()
            coreBatch.set(
                firestore.collection("khata_requests").document(uid),
                mapOf(
                    "uid" to uid,
                    "status" to KhataRequest.STATUS_APPROVED,
                    "linkedCustomerId" to cleanCustomerId,
                    "reviewedAt" to now,
                    "reviewedBy" to safeReviewer
                ),
                SetOptions.merge()
            )
            coreBatch.set(
                firestore.collection("customer_accounts").document(uid),
                mapOf(
                    "linkedCustomerId" to cleanCustomerId,
                    "khataStatus" to KhataRequest.STATUS_APPROVED,
                    "updatedAt" to now
                ),
                SetOptions.merge()
            )
            coreBatch.set(
                firestore.collection("khata_accounts").document(uid),
                summaryMap,
                SetOptions.merge()
            )
            coreBatch.commit().await()

            val current = approvedUidsByCustomerId[cleanCustomerId].orEmpty()
            approvedUidsByCustomerId[cleanCustomerId] = current + uid

            // Phase 2: Sanitized historical entry backfill with per-entry fallback
            val relevantEntries = customerLedgerEntries.filter {
                it.partyId == customer.id && com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it)
            }
            val preparedEntries = relevantEntries.map { entry ->
                buildPrivateKhataEntryPair(entry, mirrorDetailsByEntryId[entry.id])
            }
            val entriesCollection = firestore.collection("khata_accounts")
                .document(uid)
                .collection("entries")

            var failedEntryCount = 0
            for (chunk in preparedEntries.chunked(350)) {
                try {
                    val entryBatch = firestore.batch()
                    for ((safeEntryId, entryMap) in chunk) {
                        entryBatch.set(
                            entriesCollection.document(safeEntryId),
                            entryMap,
                            SetOptions.merge()
                        )
                    }
                    entryBatch.commit().await()
                } catch (batchErr: Exception) {
                    if (batchErr is CancellationException) throw batchErr
                    Log.w(TAG, "Khata entry backfill chunk failed (${batchErr.message}); retrying entries individually")
                    for ((safeEntryId, entryMap) in chunk) {
                        try {
                            entriesCollection.document(safeEntryId)
                                .set(entryMap, SetOptions.merge())
                                .await()
                        } catch (entryErr: Exception) {
                            if (entryErr is CancellationException) throw entryErr
                            failedEntryCount++
                            DataSyncManager.recordError(
                                "Khata entry backfill skipped ($safeEntryId): ${entryErr.message}",
                                entryErr.stackTraceToString(),
                                entryErr
                            )
                        }
                    }
                }
            }
            if (failedEntryCount > 0) {
                Log.w(TAG, "Approved Khata for $uid with $failedEntryCount skipped legacy entries")
            }

            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Approve Khata request error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Rejects a pending Khata request so the customer sees "Please contact the store".
     */
    suspend fun rejectKhataRequest(uid: String, reviewedBy: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return Result.failure(IllegalArgumentException("Missing UID"))
        return try {
            val now = System.currentTimeMillis()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("khata_requests").document(cleanUid),
                mapOf(
                    "status" to KhataRequest.STATUS_REJECTED,
                    "reviewedAt" to now,
                    "reviewedBy" to reviewedBy
                ),
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("customer_accounts").document(cleanUid),
                mapOf(
                    "khataStatus" to KhataRequest.STATUS_REJECTED,
                    "updatedAt" to now
                ),
                SetOptions.merge()
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Reject Khata request error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Revokes a customer's Private Online Khata access: clears `linkedCustomerId`,
     * marks `khataStatus = REVOKED` on `customer_accounts/{uid}` and `khata_requests/{uid}`,
     * and deletes `khata_accounts/{uid}` plus all its `entries` subcollection docs.
     */
    suspend fun revokeCustomerKhataAccess(
        uid: String,
        customerId: String,
        reviewedBy: String
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return Result.failure(IllegalArgumentException("Missing UID"))
        return try {
            val now = System.currentTimeMillis()
            val entryDocs = runCatching {
                firestore.collection("khata_accounts")
                    .document(cleanUid)
                    .collection("entries")
                    .getQueryTracked(appContext, "khata_accounts/$cleanUid/entries")
                    .documents
            }.getOrDefault(emptyList())

            val ops = mutableListOf<WriteBatch.() -> Unit>()
            for (doc in entryDocs) {
                ops.add { delete(doc.reference) }
            }
            ops.add {
                delete(firestore.collection("khata_accounts").document(cleanUid))
            }
            ops.add {
                set(
                    firestore.collection("customer_accounts").document(cleanUid),
                    mapOf(
                        "linkedCustomerId" to "",
                        "khataStatus" to KhataRequest.STATUS_REVOKED,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
            }
            ops.add {
                set(
                    firestore.collection("khata_requests").document(cleanUid),
                    mapOf(
                        "uid" to cleanUid,
                        "status" to KhataRequest.STATUS_REVOKED,
                        "linkedCustomerId" to "",
                        "reviewedAt" to now,
                        "reviewedBy" to reviewedBy
                    ),
                    SetOptions.merge()
                )
            }

            for (chunk in ops.chunked(380)) {
                val batch = firestore.batch()
                chunk.forEach { applyOp -> batch.applyOp() }
                batch.commit().await()
            }

            val cleanCustomerId = customerId.trim()
            if (cleanCustomerId.isNotBlank()) {
                val updated = approvedUidsByCustomerId[cleanCustomerId].orEmpty() - cleanUid
                if (updated.isEmpty()) approvedUidsByCustomerId.remove(cleanCustomerId)
                else approvedUidsByCustomerId[cleanCustomerId] = updated
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Revoke Khata access error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Resets a rejected or revoked Khata request by deleting `khata_requests/{uid}` and clearing
     * stale `khataStatus` / `linkedCustomerId` on `customer_accounts/{uid}` so the customer can
     * submit a fresh Khata access request from the web store.
     */
    suspend fun resetKhataRequest(uid: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return Result.failure(IllegalArgumentException("Missing UID"))
        return try {
            val now = System.currentTimeMillis()
            val batch = firestore.batch()
            batch.delete(firestore.collection("khata_requests").document(cleanUid))
            batch.set(
                firestore.collection("customer_accounts").document(cleanUid),
                mapOf(
                    "khataStatus" to "",
                    "linkedCustomerId" to "",
                    "updatedAt" to now
                ),
                SetOptions.merge()
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Reset Khata request error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Snapshot listeners flow for Incoming Online Orders
    fun streamOrders(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<OnlineOrder>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "orders", restartReason)
        val registration = firestore.collection("orders")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Orders snapshot error", error)
                    if (handleListenerError("Orders", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Orders snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "orders",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("orders", snapshot, hasServerSnapshot)
                    val orders = snapshot.documents
                        .mapNotNull { docToOnlineOrder(it) }
                        .sortedByDescending { it.createdAt }
                    trySend(RemoteSnapshot(orders, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchOrdersOnce(): Result<List<OnlineOrder>> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val snapshot = try {
                firestore.collection("orders").getQueryTracked(appContext, "orders", Source.SERVER)
            } catch (_: Exception) {
                firestore.collection("orders").getQueryTracked(appContext, "orders")
            }
            val orders = snapshot.documents
                .mapNotNull { docToOnlineOrder(it) }
                .sortedByDescending { it.createdAt }
            Result.success(orders)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Manual orders refresh error", e)
            DataSyncManager.recordError("Orders refresh error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(
        order: OnlineOrder,
        newStatus: String,
        reason: String = "",
        paymentStatus: String? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val now = System.currentTimeMillis()
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus,
                "updatedAt" to now
            )
            if (reason.isNotBlank()) {
                updates["cancellationReason"] = reason
                updates["rejectionReason"] = reason
            }
            if (!paymentStatus.isNullOrBlank()) {
                updates["paymentStatus"] = paymentStatus
            }
            firestore.collection("orders").document(order.id)
                .set(updates, SetOptions.merge())
                .await()

            val refId = order.orderNumber.ifBlank { order.id }
            if (refId.isNotBlank()) {
                try {
                    firestore.collection("order_refs").document(refId)
                        .set(updates, SetOptions.merge())
                        .await()
                } catch (_: Exception) {
                }
            }

            val wasCompleted = order.normalizedStatus in setOf("COMPLETED", "DELIVERED")
            val isNowCompleted = newStatus.uppercase(Locale.ROOT) in setOf("COMPLETED", "DELIVERED")
            if (!wasCompleted && isNowCompleted && order.customerId.isNotBlank()) {
                try {
                    firestore.collection("customer_accounts").document(order.customerId)
                        .set(
                            mapOf(
                                "completedOrderCount" to FieldValue.increment(1L),
                                "updatedAt" to now
                            ),
                            SetOptions.merge()
                        )
                        .await()
                } catch (_: Exception) {
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Order status update error", e)
            DataSyncManager.recordError("Order update error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates a pending online order's edited items, recalculated totals/delivery fee,
     * original-order snapshot, and "Updated by store" metadata in both `orders/{orderId}` and
     * `order_refs/{orderNumber}` via a single WriteBatch. Never deducts stock or creates a Sale.
     */
    suspend fun saveEditedOnlineOrder(
        updatedOrder: OnlineOrder
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val cleanId = updatedOrder.id.trim()
        if (cleanId.isEmpty()) {
            return Result.failure(IllegalArgumentException("Order ID is missing."))
        }
        return try {
            val batch = firestore.batch()
            val orderUpdates = com.example.util.OnlineOrderEditHelper.buildOrderEditFirestoreUpdates(updatedOrder)
            batch.set(
                firestore.collection("orders").document(cleanId),
                orderUpdates,
                SetOptions.merge()
            )
            val refId = updatedOrder.orderNumber.trim().ifBlank { cleanId }
            if (refId.isNotEmpty()) {
                val refUpdates = com.example.util.OnlineOrderEditHelper.buildOrderRefEditFirestoreUpdates(updatedOrder)
                batch.set(
                    firestore.collection("order_refs").document(refId),
                    refUpdates,
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Order edit save error", e)
            DataSyncManager.recordError("Order edit save error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically commits an online order completion into a normal POS Sale in ONE Firestore transaction:
     * - Reads and rejects if `orders/{orderId}` is already COMPLETED/DELIVERED/CANCELLED/REJECTED or `sales/{saleId}` exists
     * - Reads live `products/{productId}` stock and deducts safely without ever going negative
     * - Writes `sales/{saleId}` (with embedded items), updated `products/{productId}` + `public_catalog/{productId}`,
     *   Customer Khata balance + all `ledger_entries` (credit and/or excess cash adjustment) + public & private mirrors,
     *   `orders/{orderId}` & `order_refs/{refId}` status/payment updates, and `customer_accounts.completedOrderCount`.
     */
    suspend fun commitOnlineOrderCompletionAtomically(
        plan: com.example.util.OnlineOrderCompletionPlan,
        catalogMirrorProducts: List<Product> = emptyList()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        return try {
            val orderDocRef = firestore.collection("orders").document(plan.order.id)
            val saleDocRef = firestore.collection("sales").document(plan.sale.id)
            val catalogCol = firestore.collection(
                com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG
            )
            val catalogMirrorIds = catalogMirrorProducts.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
            val customerLinkedUids = plan.updatedCustomer?.let { getLinkedUidsForCustomer(it.id) }.orEmpty()
            val ledgerLinkedUidsByParty = plan.allLedgerEntries
                .filter { com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it) }
                .map { it.partyId }
                .distinct()
                .associateWith { getLinkedUidsForCustomer(it) }

            firestore.runTransaction { transaction ->
                // --- READ PHASE (all transaction.get calls must precede any writes) ---
                val orderSnap = transaction.getDocumentTracked(appContext, orderDocRef, "orders/${plan.order.id}")
                val serverOrderStatus = orderSnap.getString("status")?.trim().orEmpty()
                if (com.example.util.OnlineOrderSaleHelper.isCompletedStatus(serverOrderStatus)) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already completed.")
                }
                if (com.example.util.OnlineOrderSaleHelper.isCancelledOrRejectedStatus(serverOrderStatus)) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already cancelled.")
                }

                val saleSnap = transaction.getDocumentTracked(appContext, saleDocRef, "sales/${plan.sale.id}")
                if (saleSnap.exists()) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already completed.")
                }

                val resolvedProducts = plan.updatedProducts.map { prod ->
                    val prodRef = firestore.collection("products").document(prod.id)
                    val prodSnap = transaction.getDocumentTracked(appContext, prodRef, "products/${prod.id}")
                    val liveNextStock = if (prodSnap.exists()) {
                        val serverStock = (prodSnap.get("currentStock") as? Number)?.toDouble() ?: prod.currentStock
                        val deductBase = plan.productBaseDeductions[prod.id] ?: 0.0
                        com.example.util.PosCartLogic.roundClean(
                            (serverStock - deductBase).coerceAtLeast(0.0),
                            3
                        )
                    } else {
                        prod.currentStock.coerceAtLeast(0.0)
                    }
                    prod.copy(currentStock = liveNextStock)
                }

                val resolvedCustomer = plan.updatedCustomer?.let { cust ->
                    val custRef = firestore.collection("customers").document(cust.id)
                    val custSnap = transaction.getDocumentTracked(appContext, custRef, "customers/${cust.id}")
                    val serverBalDouble = (custSnap.get("balance") as? Number)?.toDouble()
                    if (custSnap.exists() && serverBalDouble != null && serverBalDouble.isFinite()) {
                        val serverBalPaise = com.example.util.CompleteOrderCheckoutLogic
                            .rupeesToPaise(serverBalDouble)
                            .coerceAtLeast(0L)
                        val nextBalPaise = (serverBalPaise + plan.dueAddedPaise - plan.khataDepositPaise)
                            .coerceAtLeast(0L)
                        cust.copy(
                            balance = com.example.util.CompleteOrderCheckoutLogic.paiseToRupees(nextBalPaise)
                        )
                    } else {
                        cust
                    }
                }

                // --- WRITE PHASE (all mutations committed atomically together) ---
                // 1. Sale (with embedded items)
                transaction.set(
                    saleDocRef,
                    saleToMap(plan.sale, plan.saleItems),
                    SetOptions.merge()
                )

                // 2. Deducted Product stock & Public catalog mirror
                for (product in resolvedProducts) {
                    transaction.set(
                        firestore.collection("products").document(product.id),
                        productToMap(product),
                        SetOptions.merge()
                    )
                    if (product.id in catalogMirrorIds) {
                        transaction.set(
                            catalogCol.document(product.id),
                            com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                product = product,
                                updatedAtValue = FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                // 3. Khata customer balance + private khata_accounts summary
                if (resolvedCustomer != null) {
                    transaction.set(
                        firestore.collection("customers").document(resolvedCustomer.id),
                        customerToMap(resolvedCustomer),
                        SetOptions.merge()
                    )
                    if (customerLinkedUids.isNotEmpty()) {
                        val summaryMap = buildPrivateKhataSummaryMap(resolvedCustomer)
                        for (uid in customerLinkedUids) {
                            transaction.set(
                                firestore.collection("khata_accounts").document(uid),
                                summaryMap,
                                SetOptions.merge()
                            )
                        }
                    }
                }

                // 4. All Khata ledger entries (SALE_CREDIT and/or PAYMENT_RECEIVED) + public & private mirrors
                for (entry in plan.allLedgerEntries) {
                    transaction.set(
                        firestore.collection("ledger_entries").document(entry.id),
                        ledgerEntryToMap(entry),
                        SetOptions.merge()
                    )
                    if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                        val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                            entry = entry,
                            linkedSale = plan.sale,
                            saleItems = plan.saleItems,
                            configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes,
                            onlineOrderNumber = plan.order.orderNumber
                        )
                        transaction.set(
                            firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            buildPublicLedgerEntryMap(entry, mirrorDetails),
                            SetOptions.merge()
                        )
                        val linkedUids = ledgerLinkedUidsByParty[entry.partyId].orEmpty()
                        if (linkedUids.isNotEmpty()) {
                            val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(entry, mirrorDetails)
                            for (uid in linkedUids) {
                                transaction.set(
                                    firestore.collection("khata_accounts")
                                        .document(uid)
                                        .collection("entries")
                                        .document(safeEntryId),
                                    entryMap,
                                    SetOptions.merge()
                                )
                            }
                        }
                    }
                }

                // 5. Order & order_refs status update
                val orderUpdates = linkedMapOf<String, Any>(
                    "status" to "COMPLETED",
                    "paymentStatus" to plan.orderPaymentStatus,
                    "paymentMode" to plan.orderPaymentMode,
                    "discountType" to plan.discountType,
                    "discountValue" to plan.discountValue,
                    "discountAmount" to plan.discountAmount,
                    "discountPaise" to plan.discountPaise,
                    "discountPercent" to plan.discountPercent,
                    "deliveryChargePaise" to plan.deliveryChargePaise,
                    "deliveryChargeWaiveReason" to plan.deliveryChargeWaiveReason,
                    "roundOffPaise" to plan.roundOffPaise,
                    "discountReason" to plan.discountReason,
                    "discountApprovedBy" to plan.discountApprovedBy,
                    "utrLast4" to plan.utrLast4,
                    "finalTotal" to plan.finalTotal,
                    "totalPaise" to com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(plan.finalTotal),
                    "updatedAt" to plan.completedAtMs
                )
                transaction.set(orderDocRef, orderUpdates, SetOptions.merge())
                if (plan.orderRefId.isNotBlank()) {
                    transaction.set(
                        firestore.collection("order_refs").document(plan.orderRefId),
                        orderUpdates,
                        SetOptions.merge()
                    )
                }

                // 6. Customer account completedOrderCount increment
                if (plan.shouldIncrementCompletedOrderCount && plan.order.customerId.isNotBlank()) {
                    transaction.set(
                        firestore.collection("customer_accounts").document(plan.order.customerId),
                        mapOf(
                            "completedOrderCount" to FieldValue.increment(1L),
                            "updatedAt" to plan.completedAtMs
                        ),
                        SetOptions.merge()
                    )
                }

                null
            }.await()

            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Atomic online order completion transaction error", e)
            DataSyncManager.recordError("Online order completion error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Creates or rotates a read-only `public_bills/{token}` document (strictly customer-safe fields),
     * revokes any previous token in the same batch, and records the active token on `sales/{saleId}`
     * and (if present) `orders/{orderId}`.
     */
    suspend fun saveOrRotatePublicBill(
        newToken: String,
        previousToken: String?,
        storeName: String,
        billNo: String,
        sale: Sale,
        items: List<SaleItem>,
        orderId: String? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val cleanNewToken = newToken.trim()
        if (cleanNewToken.length < com.example.util.PublicBillHelper.PUBLIC_BILL_TOKEN_LENGTH) {
            return Result.failure(IllegalArgumentException("Public bill token must be at least 48 characters"))
        }
        return try {
            val batch = firestore.batch()
            val payload = com.example.util.PublicBillHelper.buildPublicBillDocumentMap(
                storeName = storeName,
                billNo = billNo,
                sale = sale,
                items = items,
                createdAtValue = FieldValue.serverTimestamp()
            )
            batch.set(
                firestore.collection(com.example.util.PublicBillHelper.COLLECTION_PUBLIC_BILLS)
                    .document(cleanNewToken),
                payload
            )
            val cleanOld = previousToken?.trim().orEmpty()
            if (cleanOld.isNotBlank() && cleanOld != cleanNewToken) {
                batch.set(
                    firestore.collection(com.example.util.PublicBillHelper.COLLECTION_PUBLIC_BILLS)
                        .document(cleanOld),
                    mapOf(
                        "active" to false,
                        "revoked" to true,
                        "revokedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
            }
            if (sale.id.isNotBlank()) {
                batch.set(
                    firestore.collection("sales").document(sale.id),
                    mapOf("publicBillToken" to cleanNewToken),
                    SetOptions.merge()
                )
            }
            val cleanOrderId = orderId?.trim().orEmpty()
            if (cleanOrderId.isNotBlank()) {
                batch.set(
                    firestore.collection("orders").document(cleanOrderId),
                    mapOf("publicBillToken" to cleanNewToken),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Error saving public bill link", e)
            Result.failure(e)
        }
    }

    /**
     * Revokes a `public_bills/{token}` document and clears the active token on the sale & order.
     */
    suspend fun revokePublicBill(
        token: String,
        saleId: String,
        orderId: String? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val cleanToken = token.trim()
        return try {
            val batch = firestore.batch()
            if (cleanToken.isNotBlank()) {
                batch.set(
                    firestore.collection(com.example.util.PublicBillHelper.COLLECTION_PUBLIC_BILLS)
                        .document(cleanToken),
                    mapOf(
                        "active" to false,
                        "revoked" to true,
                        "revokedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
            }
            if (saleId.isNotBlank()) {
                batch.set(
                    firestore.collection("sales").document(saleId),
                    mapOf("publicBillToken" to ""),
                    SetOptions.merge()
                )
            }
            val cleanOrderId = orderId?.trim().orEmpty()
            if (cleanOrderId.isNotBlank()) {
                batch.set(
                    firestore.collection("orders").document(cleanOrderId),
                    mapOf("publicBillToken" to ""),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Error revoking public bill link", e)
            Result.failure(e)
        }
    }

    /**
     * Records ONLY that staff tapped share/copy for the bill link (never claims WhatsApp delivery).
     */
    suspend fun recordPublicBillLinkShared(
        saleId: String,
        orderId: String? = null,
        sharedAtMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        return try {
            val batch = firestore.batch()
            if (saleId.isNotBlank()) {
                batch.set(
                    firestore.collection("sales").document(saleId),
                    mapOf("billLinkSharedAtMs" to sharedAtMs),
                    SetOptions.merge()
                )
            }
            val cleanOrderId = orderId?.trim().orEmpty()
            if (cleanOrderId.isNotBlank()) {
                batch.set(
                    firestore.collection("orders").document(cleanOrderId),
                    mapOf("billLinkSharedAtMs" to sharedAtMs),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Error recording public bill link shared timestamp", e)
            Result.failure(e)
        }
    }

    // Push local Product (optionally mirroring safe public_catalog/{productId} in the same WriteBatch)
    suspend fun pushProduct(product: Product, mirrorCatalog: Boolean = false): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (product.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Product ID is blank"))
        }
        return try {
            val map = productToMap(product)
            if (!mirrorCatalog) {
                firestore.collection("products").document(product.id).set(map, SetOptions.merge()).await()
            } else {
                val batch = firestore.batch()
                batch.set(
                    firestore.collection("products").document(product.id),
                    map,
                    SetOptions.merge()
                )
                batch.set(
                    firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                        .document(product.id),
                    com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                        product = product,
                        updatedAtValue = FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push product error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Batch push pending/seeded Products + eligible public_catalog mirrors in photo-safe chunks with per-batch timeout
    suspend fun pushProductsBatch(
        products: List<Product>,
        catalogMirrorIds: Set<String>,
        maxOpsPerBatch: Int = TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS,
        maxBytesPerBatch: Int = TransferBatchPolicy.TRANSFER_MAX_BATCH_BYTES,
        perBatchTimeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS,
        shouldStop: () -> Boolean = { false },
        onBatchCommitted: suspend (
            committedProducts: List<Product>,
            committedMirrorIds: Set<String>,
            batchIndex: Int,
            totalBatches: Int
        ) -> Unit = { _, _, _, _ -> }
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val validProducts = products.filter { it.id.isNotBlank() }
        if (validProducts.isEmpty()) return Result.success(Unit)
        return try {
            val productsCol = firestore.collection("products")
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)

            val payloadItems = validProducts.map { product ->
                val safeImage = TransferBatchPolicy.sanitizeInlineMediaForCloud(product.imageUri)
                val safeProduct = if (safeImage == product.imageUri) product else product.copy(imageUri = safeImage)
                val mirror = safeProduct.id in catalogMirrorIds
                val neededOps = if (mirror) 2 else 1
                val productBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeProduct.imageUri.length
                val mirrorBytes = if (mirror) {
                    com.example.util.OnlineCatalogPublisher.estimateCatalogPayloadBytes(safeProduct)
                } else 0
                BatchPayloadItem(
                    item = safeProduct,
                    opCount = neededOps,
                    approxBytes = productBytes + mirrorBytes
                )
            }

            val chunks = TransferBatchPolicy.chunkItemsForTransfer(
                items = payloadItems,
                maxOps = maxOpsPerBatch,
                maxBytes = maxBytesPerBatch
            )

            for ((index, chunk) in chunks.withIndex()) {
                if (shouldStop()) {
                    return Result.failure(CancellationException("Product batch upload paused by user"))
                }
                val batch = firestore.batch()
                val chunkMirrorIds = mutableSetOf<String>()
                for (product in chunk) {
                    batch.set(productsCol.document(product.id), productToMap(product), SetOptions.merge())
                    if (product.id in catalogMirrorIds) {
                        chunkMirrorIds.add(product.id)
                        batch.set(
                            catalogCol.document(product.id),
                            com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                product = product,
                                updatedAtValue = FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                withTimeout(perBatchTimeoutMs) {
                    batch.commit().await()
                }
                onBatchCommitted(chunk, chunkMirrorIds, index + 1, chunks.size)
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Product cloud upload timed out after ${perBatchTimeoutMs / 1000}s"
            Log.w(TAG, msg, e)
            DataSyncManager.recordError(msg, e.stackTraceToString(), e)
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Batch push products error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Throttled batched update of public_catalog stock/availability only for eligible products
    suspend fun mirrorCatalogStockBatch(products: List<Product>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val validProducts = products.filter { it.id.isNotBlank() }.distinctBy { it.id }
        if (validProducts.isEmpty()) return Result.success(Unit)
        return try {
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            for (chunk in com.example.util.OnlineCatalogPublisher.chunkProductsForBatch(validProducts)) {
                val batch = firestore.batch()
                for (product in chunk) {
                    batch.set(
                        catalogCol.document(product.id),
                        com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                            product = product,
                            updatedAtValue = FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Catalog stock batch mirror error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Sparsely patches ONLY `lowStockDismissed`, calibrated `updatedAt`, and `serverUpdatedAt`
     * on existing cloud `products` documents so dismissing/restoring alerts on one device never
     * overwrites newer stock quantities, prices, or photos from another device.
     *
     * Returns any product IDs missing in Firestore (`NOT_FOUND`) so the caller can upload full
     * product documents strictly for those missing IDs.
     */
    suspend fun patchProductsLowStockDismissed(
        updates: List<Pair<String, Boolean>>
    ): Result<Set<String>> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val valid = updates
            .map { (id, dismissed) -> id.trim() to dismissed }
            .filter { (id, _) -> id.isNotEmpty() }
            .distinctBy { it.first }
        if (valid.isEmpty()) return Result.success(emptySet())

        return try {
            ensureNetworkEnabled()
            val productsCol = firestore.collection("products")
            val missingIds = linkedSetOf<String>()
            for (chunk in valid.chunked(TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS)) {
                val writeUpdatedAtMs = com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
                val batch = firestore.batch()
                for ((productId, dismissed) in chunk) {
                    batch.update(
                        productsCol.document(productId),
                        mapOf(
                            "lowStockDismissed" to dismissed,
                            "updatedAt" to writeUpdatedAtMs,
                            "serverUpdatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                try {
                    withTimeout(TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS) {
                        batch.commit().await()
                    }
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        for ((productId, dismissed) in chunk) {
                            val singleUpdatedAtMs = com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
                            try {
                                withTimeout(TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS) {
                                    productsCol.document(productId).update(
                                        mapOf(
                                            "lowStockDismissed" to dismissed,
                                            "updatedAt" to singleUpdatedAtMs,
                                            "serverUpdatedAt" to FieldValue.serverTimestamp()
                                        )
                                    ).await()
                                }
                            } catch (singleErr: FirebaseFirestoreException) {
                                if (singleErr.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                                    missingIds.add(productId)
                                } else {
                                    throw singleErr
                                }
                            }
                        }
                    } else {
                        throw e
                    }
                }
            }
            Result.success(missingIds)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Low-stock alert sync failed",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "products",
                operation = "low_stock_alert_update"
            )
            val rawOrFriendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Result.failure(IllegalStateException(rawOrFriendly.messageEn, e))
        }
    }

    // Delete Product + its public_catalog mirror + its product_full_images doc in the same Firestore WriteBatch
    suspend fun deleteProduct(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (id.isBlank()) {
            return Result.failure(IllegalArgumentException("Product ID is blank"))
        }
        return try {
            val now = com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("products").document(id),
                mapOf(
                    "id" to id,
                    "isDeleted" to true,
                    "deletedAt" to now,
                    "updatedAt" to now,
                    "serverUpdatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            batch.delete(
                firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                    .document(id)
            )
            batch.delete(firestore.collection("product_full_images").document(id))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete product error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Push full-resolution (~1000px) product photo to separate product_full_images/{productId} collection
    suspend fun pushProductFullImage(
        productId: String,
        fullImageData: String,
        thumbHash: String,
        width: Int,
        height: Int
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (productId.isBlank() || fullImageData.isBlank()) {
            return Result.failure(IllegalArgumentException("Product ID or full image data is blank"))
        }
        if (fullImageData.length > com.example.util.PhotoCompressor.PRODUCT_FULL_MAX_CHARS) {
            return Result.failure(IllegalArgumentException("Full image exceeds Firestore safe size limit"))
        }
        return try {
            val payload = hashMapOf<String, Any>(
                "productId" to productId,
                "fullImageData" to fullImageData,
                "thumbHash" to thumbHash,
                "width" to width,
                "height" to height,
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("product_full_images")
                .document(productId)
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Push product full image failed for $productId: ${e.message}")
            Result.failure(e)
        }
    }

    // On-demand single-doc fetch of full-resolution (~1000px) product photo for the preview dialog
    suspend fun fetchProductFullImage(productId: String): Result<String?> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (productId.isBlank()) return Result.success(null)
        return try {
            val snap = firestore.collection("product_full_images")
                .document(productId)
                .getDocumentTracked(appContext, "product_full_images/$productId")
            val data = if (snap.exists()) {
                snap.getString("fullImageData")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            Result.success(data)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Fetch product full image failed for $productId: ${e.message}")
            Result.failure(e)
        }
    }

    // Delete separate full-resolution product photo when photo is cleared from a product
    suspend fun deleteProductFullImage(productId: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (productId.isBlank()) return Result.success(Unit)
        return try {
            firestore.collection("product_full_images")
                .document(productId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Delete product full image failed for $productId: ${e.message}")
            Result.failure(e)
        }
    }

    // Push Product Batch
    suspend fun pushBatch(batch: ProductBatch): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = batchToMap(batch)
            firestore.collection("product_batches").document(batch.id).set(map, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push batch error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Delete Product Batch
    suspend fun deleteBatch(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            firestore.collection("product_batches").document(id).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete batch error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Push local Sale (embeds line items inside the sales doc to cut Spark writes & reads by ~80%)
    suspend fun pushSale(sale: Sale, items: List<SaleItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val saleMap = saleToMap(sale, items)
            firestore.collection("sales").document(sale.id).set(saleMap, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Push sale error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun updateSaleDuplicateDismissed(saleId: String, dismissed: Boolean = true): Result<Unit> {
        val cleanId = saleId.trim()
        if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Blank saleId"))
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            firestore.collection("sales")
                .document(cleanId)
                .set(
                    mapOf(
                        "id" to cleanId,
                        "duplicateDismissed" to dismissed,
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Dismiss duplicate error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun pushHeldBill(sale: Sale, items: List<SaleItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val heldMap = heldBillToMap(sale, items)
            firestore.collection("held_bills").document(sale.id).set(heldMap).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Push held bill error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun deleteHeldBill(billId: String): Result<Unit> {
        val cleanId = billId.trim()
        if (cleanId.isBlank()) return Result.success(Unit)
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            firestore.collection("held_bills").document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Delete held bill error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically claims and removes a held bill in Firestore so only the first device to
     * resume it receives the bill; a concurrent second device gets [HeldBillClaimResult.AlreadyResumed].
     */
    suspend fun claimAndDeleteHeldBillAtomically(billId: String): HeldBillClaimResult {
        val cleanId = billId.trim()
        if (cleanId.isBlank()) return HeldBillClaimResult.AlreadyResumed
        val firestore = db ?: return HeldBillClaimResult.Failed("Firestore not initialized")
        return try {
            ensureNetworkEnabled()
            val docRef = firestore.collection("held_bills").document(cleanId)
            firestore.runTransaction { tx ->
                val snap = tx.getDocumentTracked(appContext, docRef, "held_bills/$cleanId")
                if (!snap.exists()) {
                    return@runTransaction HeldBillClaimResult.AlreadyResumed
                }
                val parsed = FirestoreDocMappers.docToHeldBillWithItems(snap)
                    ?: throw IllegalStateException("Held bill $cleanId has invalid data")
                tx.delete(docRef)
                HeldBillClaimResult.Claimed(parsed.first.copy(needsSync = false), parsed.second)
            }.await()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            HeldBillClaimResult.Failed(friendly.messageEn, e)
        }
    }

    /**
     * Atomically commits a completed sale (with embedded line items), stock deductions on products,
     * and (for Credit sales with dueAmount > 0) the updated customer Khata balance + ledger entry
     * in a single Firestore WriteBatch. If any operation fails, nothing is committed.
     */
    suspend fun commitSaleAtomically(
        sale: Sale,
        items: List<SaleItem>,
        updatedProducts: List<Product>,
        updatedCustomer: Customer?,
        ledgerEntry: LedgerEntry? = null,
        ledgerEntries: List<LedgerEntry> = emptyList(),
        catalogMirrorProducts: List<Product> = emptyList(),
        updatedCoupon: RewardCoupon? = null,
        loyaltyTransactions: List<LoyaltyTransaction> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = "",
        onCashBalancesCommitted: ((CashBalancesEntity) -> Unit)? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val allEntries = buildList {
                if (ledgerEntry != null) add(ledgerEntry)
                addAll(ledgerEntries)
            }
            val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes

            fun applySaleWritesToBatch(batch: WriteBatch) {
                batch.set(
                    firestore.collection("sales").document(sale.id),
                    saleToMap(sale, items),
                    SetOptions.merge()
                )
                for (product in updatedProducts) {
                    batch.set(
                        firestore.collection("products").document(product.id),
                        productToMap(product),
                        SetOptions.merge()
                    )
                }
                if (catalogMirrorProducts.isNotEmpty()) {
                    val catalogCol = firestore.collection(
                        com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG
                    )
                    for (catalogProd in catalogMirrorProducts) {
                        if (catalogProd.id.isNotBlank()) {
                            batch.set(
                                catalogCol.document(catalogProd.id),
                                com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                    product = catalogProd,
                                    updatedAtValue = FieldValue.serverTimestamp()
                                )
                            )
                        }
                    }
                }
                if (updatedCustomer != null) {
                    batch.set(
                        firestore.collection("customers").document(updatedCustomer.id),
                        customerToMap(updatedCustomer),
                        SetOptions.merge()
                    )
                    appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                }
                for (entry in allEntries) {
                    val ledgerMap = ledgerEntryToMap(entry)
                    batch.set(
                        firestore.collection("ledger_entries").document(entry.id),
                        ledgerMap,
                        SetOptions.merge()
                    )
                    if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                        val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                            entry = entry,
                            linkedSale = sale,
                            saleItems = items,
                            configuredPaymentModes = configuredModes
                        )
                        batch.set(
                            firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            buildPublicLedgerEntryMap(entry, mirrorDetails),
                            SetOptions.merge()
                        )
                        appendPrivateKhataEntryToBatch(firestore, batch, entry, mirrorDetails)
                    }
                }
                if (updatedCoupon != null && updatedCoupon.id.isNotBlank()) {
                    batch.set(
                        firestore.collection("reward_coupons").document(updatedCoupon.id),
                        rewardCouponToMap(updatedCoupon),
                        SetOptions.merge()
                    )
                }
                for (tx in loyaltyTransactions) {
                    if (tx.id.isNotBlank()) {
                        batch.set(
                            firestore.collection("loyalty_transactions").document(tx.id),
                            loyaltyTransactionToMap(tx),
                            SetOptions.merge()
                        )
                    }
                }
            }

            if (cashLedgerEntries.isEmpty()) {
                val batch = firestore.batch()
                applySaleWritesToBatch(batch)
                batch.commit().await()
            } else {
                val linkedUidsForCustomer = if (updatedCustomer != null) {
                    getLinkedUidsForCustomer(updatedCustomer.id)
                } else {
                    emptySet()
                }
                val estimatedOps = 2 + updatedProducts.size + catalogMirrorProducts.size +
                    (if (updatedCustomer != null) 1 + linkedUidsForCustomer.size else 0) +
                    allEntries.size * 3 + loyaltyTransactions.size + cashLedgerEntries.size * 2 + 2

                if (estimatedOps <= 420) {
                    val committedBalances = firestore.runTransaction { tx ->
                        // ALL reads MUST precede any writes in Firestore transactions
                        val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)

                        tx.set(
                            firestore.collection("sales").document(sale.id),
                            saleToMap(sale, items),
                            SetOptions.merge()
                        )
                        for (product in updatedProducts) {
                            tx.set(
                                firestore.collection("products").document(product.id),
                                productToMap(product),
                                SetOptions.merge()
                            )
                        }
                        if (catalogMirrorProducts.isNotEmpty()) {
                            val catalogCol = firestore.collection(
                                com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG
                            )
                            for (catalogProd in catalogMirrorProducts) {
                                if (catalogProd.id.isNotBlank()) {
                                    tx.set(
                                        catalogCol.document(catalogProd.id),
                                        com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                            product = catalogProd,
                                            updatedAtValue = FieldValue.serverTimestamp()
                                        )
                                    )
                                }
                            }
                        }
                        if (updatedCustomer != null) {
                            tx.set(
                                firestore.collection("customers").document(updatedCustomer.id),
                                customerToMap(updatedCustomer),
                                SetOptions.merge()
                            )
                            if (linkedUidsForCustomer.isNotEmpty()) {
                                val summaryMap = buildPrivateKhataSummaryMap(updatedCustomer)
                                for (uid in linkedUidsForCustomer) {
                                    tx.set(
                                        firestore.collection("khata_accounts").document(uid),
                                        summaryMap,
                                        SetOptions.merge()
                                    )
                                }
                            }
                        }
                        for (entry in allEntries) {
                            val ledgerMap = ledgerEntryToMap(entry)
                            tx.set(
                                firestore.collection("ledger_entries").document(entry.id),
                                ledgerMap,
                                SetOptions.merge()
                            )
                            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                                val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                                    entry = entry,
                                    linkedSale = sale,
                                    saleItems = items,
                                    configuredPaymentModes = configuredModes
                                )
                                tx.set(
                                    firestore.collection("customers")
                                        .document(entry.partyId)
                                        .collection("public_ledger")
                                        .document(entry.id),
                                    buildPublicLedgerEntryMap(entry, mirrorDetails),
                                    SetOptions.merge()
                                )
                                val entryUids = getLinkedUidsForCustomer(entry.partyId)
                                if (entryUids.isNotEmpty()) {
                                    val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(entry, mirrorDetails)
                                    for (uid in entryUids) {
                                        tx.set(
                                            firestore.collection("khata_accounts")
                                                .document(uid)
                                                .collection("entries")
                                                .document(safeEntryId),
                                            entryMap,
                                            SetOptions.merge()
                                        )
                                    }
                                }
                            }
                        }
                        if (updatedCoupon != null && updatedCoupon.id.isNotBlank()) {
                            tx.set(
                                firestore.collection("reward_coupons").document(updatedCoupon.id),
                                rewardCouponToMap(updatedCoupon),
                                SetOptions.merge()
                            )
                        }
                        for (loyaltyTx in loyaltyTransactions) {
                            if (loyaltyTx.id.isNotBlank()) {
                                tx.set(
                                    firestore.collection("loyalty_transactions").document(loyaltyTx.id),
                                    loyaltyTransactionToMap(loyaltyTx),
                                    SetOptions.merge()
                                )
                            }
                        }

                        writeCashLedgerTxState(
                            firestore = firestore,
                            tx = tx,
                            prepared = cashState,
                            incomingEntries = cashLedgerEntries,
                            updatedByName = updatedByName
                        )
                    }.await()
                    committedBalances?.let { onCashBalancesCommitted?.invoke(it) }
                } else {
                    val batch = firestore.batch()
                    applySaleWritesToBatch(batch)
                    batch.commit().await()
                    val cashRes = commitCashLedgerAndBalanceBatch(
                        entries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                    if (cashRes.isFailure) {
                        return Result.failure(cashRes.exceptionOrNull() ?: Exception("Cash ledger transaction failed"))
                    }
                    cashRes.getOrNull()?.let { onCashBalancesCommitted?.invoke(it) }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic sale commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Delete Sale, its SaleItems, linked LedgerEntries (and public_ledger / khata_accounts mirrors) from Firestore.
    // Confirms against the Firestore server within a bounded timeout so offline/stalled calls return Result.failure
    // and never prematurely discard local soft-delete tombstones.
    suspend fun deleteSale(
        saleId: String,
        itemIds: List<String> = emptyList(),
        ledgerEntryIds: List<String> = emptyList(),
        customerId: String = "",
        updatedCustomer: Customer? = null,
        publicBillToken: String = "",
        cashLedgerReversals: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = ""
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val cleanSaleId = saleId.trim()
        if (cleanSaleId.isBlank()) return Result.success(Unit)
        return try {
            withTimeout(15_000L) {
                val allItemIds = itemIds.map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
                runCatching {
                    val querySnap = firestore.collection("sale_items")
                        .whereEqualTo("saleId", cleanSaleId)
                        .getQueryTracked(appContext, "sale_items", Source.SERVER)
                    querySnap.documents.forEach { allItemIds.add(it.id) }
                }

                val allLedgerIds = ledgerEntryIds.map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
                var resolvedCustomerId = customerId.trim()
                if (resolvedCustomerId.isBlank()) {
                    resolvedCustomerId = updatedCustomer?.id?.trim().orEmpty()
                }
                runCatching {
                    val ledgerSnap = firestore.collection("ledger_entries")
                        .whereEqualTo("referenceId", cleanSaleId)
                        .getQueryTracked(appContext, "ledger_entries", Source.SERVER)
                    ledgerSnap.documents.forEach { doc ->
                        allLedgerIds.add(doc.id)
                        if (resolvedCustomerId.isBlank() &&
                            doc.getString("partyType").equals("CUSTOMER", ignoreCase = true)
                        ) {
                            resolvedCustomerId = doc.getString("partyId")?.trim().orEmpty()
                        }
                    }
                }

                val publicLedgerMirrorIds = allLedgerIds.toMutableSet()
                val linkedUids = if (resolvedCustomerId.isNotBlank()) {
                    runCatching { getLinkedUidsForCustomer(resolvedCustomerId) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val khataEntryIdsByUid = mutableMapOf<String, MutableSet<String>>()
                linkedUids.forEach { uid ->
                    khataEntryIdsByUid[uid] = allLedgerIds.toMutableSet()
                }

                if (resolvedCustomerId.isNotBlank()) {
                    runCatching {
                        val publicLedgerSnap = firestore.collection("customers")
                            .document(resolvedCustomerId)
                            .collection("public_ledger")
                            .whereEqualTo("referenceId", cleanSaleId)
                            .getQueryTracked(appContext, "public_ledger", Source.SERVER)
                        publicLedgerSnap.documents.forEach { doc ->
                            publicLedgerMirrorIds.add(doc.id)
                        }
                    }
                    for (uid in linkedUids) {
                        runCatching {
                            val khataEntriesSnap = firestore.collection("khata_accounts")
                                .document(uid)
                                .collection("entries")
                                .whereEqualTo("referenceId", cleanSaleId)
                                .getQueryTracked(appContext, "khata_account_entries", Source.SERVER)
                            val bucket = khataEntryIdsByUid.getOrPut(uid) { mutableSetOf() }
                            khataEntriesSnap.documents.forEach { doc -> bucket.add(doc.id) }
                        }
                    }
                }

                val now = System.currentTimeMillis()
                val batchOps = LinkedHashMap<String, com.google.firebase.firestore.WriteBatch.() -> Unit>()

                val saleRef = firestore.collection("sales").document(cleanSaleId)
                batchOps[saleRef.path] = {
                    set(
                        saleRef,
                        mapOf(
                            "id" to cleanSaleId,
                            "isDeleted" to true,
                            "deletedAt" to now,
                            "updatedAt" to now
                        ),
                        SetOptions.merge()
                    )
                }
                allItemIds.forEach { itemId ->
                    val itemRef = firestore.collection("sale_items").document(itemId)
                    batchOps[itemRef.path] = { delete(itemRef) }
                }
                allLedgerIds.forEach { entryId ->
                    val ledgerRef = firestore.collection("ledger_entries").document(entryId)
                    batchOps[ledgerRef.path] = {
                        set(
                            ledgerRef,
                            mapOf(
                                "id" to entryId,
                                "isDeleted" to true,
                                "deletedAt" to now,
                                "updatedAt" to now
                            ),
                            SetOptions.merge()
                        )
                    }
                }
                if (resolvedCustomerId.isNotBlank()) {
                    publicLedgerMirrorIds.forEach { entryId ->
                        val mirrorRef = firestore.collection("customers")
                            .document(resolvedCustomerId)
                            .collection("public_ledger")
                            .document(entryId)
                        batchOps[mirrorRef.path] = { delete(mirrorRef) }
                    }
                    khataEntryIdsByUid.forEach { (uid, entryIds) ->
                        entryIds.forEach { entryId ->
                            val khataEntryRef = firestore.collection("khata_accounts")
                                .document(uid)
                                .collection("entries")
                                .document(entryId)
                            batchOps[khataEntryRef.path] = { delete(khataEntryRef) }
                        }
                    }
                }
                val cleanToken = publicBillToken.trim()
                if (cleanToken.isNotBlank()) {
                    val publicBillRef = firestore.collection("public_bills").document(cleanToken)
                    batchOps[publicBillRef.path] = { delete(publicBillRef) }
                }

                val opChunks = batchOps.values.toList().chunked(380)
                if (opChunks.isEmpty()) {
                    if (updatedCustomer != null) {
                        val batch = firestore.batch()
                        batch.set(
                            firestore.collection("customers").document(updatedCustomer.id),
                            customerToMap(updatedCustomer),
                            SetOptions.merge()
                        )
                        appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                        batch.commit().await()
                    }
                } else {
                    opChunks.forEachIndexed { index, chunk ->
                        val batch = firestore.batch()
                        chunk.forEach { applyOp -> batch.applyOp() }
                        if (index == opChunks.lastIndex && updatedCustomer != null) {
                            batch.set(
                                firestore.collection("customers").document(updatedCustomer.id),
                                customerToMap(updatedCustomer),
                                SetOptions.merge()
                            )
                            appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                        }
                        batch.commit().await()
                    }
                }

                if (cashLedgerReversals.isNotEmpty()) {
                    val cashRevRes = commitCashLedgerAndBalanceBatch(
                        entries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                    if (cashRevRes.isFailure) {
                        throw cashRevRes.exceptionOrNull() ?: Exception("Cash ledger reversal failed")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Delete sale error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    private fun docToSaleReturn(doc: DocumentSnapshot): SaleReturn? {
        return try {
            FirestoreDocMappers.docToSaleReturn(doc)?.copy(needsSync = false)
        } catch (_: Exception) {
            null
        }
    }

    private fun docToReturnItem(doc: DocumentSnapshot): ReturnItem? {
        return try {
            FirestoreDocMappers.docToReturnItem(doc)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractEmbeddedReturnItems(doc: DocumentSnapshot, returnId: String): List<ReturnItem> =
        FirestoreDocMappers.extractEmbeddedReturnItems(doc, returnId)

    // Stream SaleReturns from Firestore (including embedded items array; optionally bounded to recent window)
    fun streamSaleReturnsWithItems(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<Pair<List<SaleReturn>, List<ReturnItem>>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }
        val base = firestore.collection("sales_returns")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sales_returns", restartReason)
        val listener = query.addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
            if (error != null) {
                if (handleListenerError("SaleReturns", error)) {
                    close()
                    return@addSnapshotListener
                }
                Log.w(TAG, "streamSaleReturnsWithItems listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null) {
                hasServerSnapshot = recordStreamSnapshot("sales_returns", snapshot, hasServerSnapshot)
                val returnsList = mutableListOf<SaleReturn>()
                val embeddedItems = mutableListOf<ReturnItem>()
                for (doc in snapshot.documents) {
                    docToSaleReturn(doc)?.let { ret ->
                        returnsList.add(ret)
                        embeddedItems.addAll(extractEmbeddedReturnItems(doc, ret.id))
                    }
                }
                trySend(RemoteSnapshot(returnsList to embeddedItems, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { listener.remove() }
    }

    // Stream SaleReturns from Firestore (optionally bounded to recent window)
    fun streamSaleReturns(
        sinceMillis: Long? = null,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<SaleReturn>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }
        val base = firestore.collection("sales_returns")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "sales_returns", restartReason)
        val listener = query.addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
            if (error != null) {
                if (handleListenerError("SaleReturns", error)) {
                    close()
                    return@addSnapshotListener
                }
                Log.w(TAG, "streamSaleReturns listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null) {
                hasServerSnapshot = recordStreamSnapshot("sales_returns", snapshot, hasServerSnapshot)
                val list = snapshot.documents.mapNotNull { docToSaleReturn(it) }
                trySend(RemoteSnapshot(list, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { listener.remove() }
    }

    // Stream ReturnItems from Firestore
    fun streamReturnItems(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<ReturnItem>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "return_items", restartReason)
        val listener = firestore.collection("return_items").addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
            if (error != null) {
                if (handleListenerError("ReturnItems", error)) {
                    close()
                    return@addSnapshotListener
                }
                Log.w(TAG, "streamReturnItems listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null) {
                hasServerSnapshot = recordStreamSnapshot("return_items", snapshot, hasServerSnapshot)
                val list = snapshot.documents.mapNotNull { docToReturnItem(it) }
                trySend(RemoteSnapshot(list, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { listener.remove() }
    }

    // Push local SaleReturn + ReturnItems atomically in a single WriteBatch (embeds items on sales_returns doc too)
    suspend fun pushSaleReturn(saleReturn: com.example.data.model.SaleReturn, items: List<com.example.data.model.ReturnItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            val returnMap = saleReturnToMap(saleReturn, items)
            batch.set(firestore.collection("sales_returns").document(saleReturn.id), returnMap, SetOptions.merge())
            for (item in items) {
                if (item.id.isNotBlank()) {
                    batch.set(
                        firestore.collection("return_items").document(item.id),
                        returnItemToMap(item, saleReturn.id),
                        SetOptions.merge()
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push sale return error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Delete SaleReturn, its ReturnItems, linked LedgerEntries (and public_ledger mirror) and update Customer in Firestore
    suspend fun deleteSaleReturn(
        returnId: String,
        itemIds: List<String> = emptyList(),
        ledgerEntryIds: List<String> = emptyList(),
        customerId: String = "",
        updatedCustomer: Customer? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val allItemIds = itemIds.filter { it.isNotBlank() }.toMutableSet()
            try {
                val querySnap = firestore.collection("return_items")
                    .whereEqualTo("returnId", returnId)
                    .getQueryTracked(appContext, "return_items")
                querySnap.documents.forEach { allItemIds.add(it.id) }
            } catch (_: Exception) {
            }

            val allLedgerIds = ledgerEntryIds.filter { it.isNotBlank() }.toMutableSet()
            var resolvedCustomerId = customerId.trim()
            try {
                val ledgerSnap = firestore.collection("ledger_entries")
                    .whereEqualTo("referenceId", returnId)
                    .getQueryTracked(appContext, "ledger_entries")
                ledgerSnap.documents.forEach { doc ->
                    allLedgerIds.add(doc.id)
                    if (resolvedCustomerId.isBlank() &&
                        doc.getString("partyType").equals("CUSTOMER", ignoreCase = true)
                    ) {
                        resolvedCustomerId = doc.getString("partyId")?.trim().orEmpty()
                    }
                }
            } catch (_: Exception) {
            }

            val refsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            refsToDelete += firestore.collection("sales_returns").document(returnId)
            allItemIds.forEach { itemId ->
                refsToDelete += firestore.collection("return_items").document(itemId)
            }
            allLedgerIds.forEach { entryId ->
                refsToDelete += firestore.collection("ledger_entries").document(entryId)
                if (resolvedCustomerId.isNotBlank()) {
                    refsToDelete += firestore.collection("customers")
                        .document(resolvedCustomerId)
                        .collection("public_ledger")
                        .document(entryId)
                    for (uid in getLinkedUidsForCustomer(resolvedCustomerId)) {
                        refsToDelete += firestore.collection("khata_accounts")
                            .document(uid)
                            .collection("entries")
                            .document(entryId)
                    }
                }
            }

            val deleteChunks = refsToDelete.chunked(380)
            if (deleteChunks.isEmpty()) {
                if (updatedCustomer != null) {
                    val batch = firestore.batch()
                    batch.set(
                        firestore.collection("customers").document(updatedCustomer.id),
                        customerToMap(updatedCustomer),
                        SetOptions.merge()
                    )
                    appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                    batch.commit().await()
                }
            } else {
                deleteChunks.forEachIndexed { index, chunk ->
                    val batch = firestore.batch()
                    chunk.forEach { batch.delete(it) }
                    if (index == deleteChunks.lastIndex && updatedCustomer != null) {
                        batch.set(
                            firestore.collection("customers").document(updatedCustomer.id),
                            customerToMap(updatedCustomer),
                            SetOptions.merge()
                        )
                        appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                    }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete sale return error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Push local Customer (and mirror private khata_accounts summary ONLY if customer is linked)
    suspend fun pushCustomer(customer: Customer): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = customerToMap(customer)
            val linkedUids = getLinkedUidsForCustomer(customer.id)
            if (linkedUids.isEmpty()) {
                firestore.collection("customers").document(customer.id).set(map, SetOptions.merge()).await()
            } else {
                val batch = firestore.batch()
                batch.set(firestore.collection("customers").document(customer.id), map, SetOptions.merge())
                appendPrivateKhataSummaryToBatch(firestore, batch, customer)
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push customer error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically saves a customer and syncs/rotates/updates their `shareLinks/{token}` document
     * in a single Firestore WriteBatch.
     */
    suspend fun saveCustomerWithShareLink(
        customer: Customer,
        oldShareToken: String = "",
        customerNameChanged: Boolean = false,
        createOrRegenerateShareLink: Boolean = false
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("customers").document(customer.id),
                customerToMap(customer),
                SetOptions.merge()
            )

            val newToken = customer.shareToken.trim()
            val cleanOldToken = oldShareToken.trim()
            if (newToken.isNotBlank()) {
                val shouldCreate = createOrRegenerateShareLink ||
                    (cleanOldToken.isNotBlank() && cleanOldToken != newToken)
                if (shouldCreate) {
                    batch.set(
                        firestore.collection("shareLinks").document(newToken),
                        com.example.util.KhataLinkHelper.buildShareLinkCreateMap(
                            customerId = customer.id,
                            customerName = customer.name,
                            createdAtValue = FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                } else if (customerNameChanged) {
                    batch.set(
                        firestore.collection("shareLinks").document(newToken),
                        com.example.util.KhataLinkHelper.buildShareLinkNameUpdateMap(
                            customerId = customer.id,
                            customerName = customer.name,
                            updatedAtValue = FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                }
            }

            if (cleanOldToken.isNotBlank() && cleanOldToken != newToken) {
                batch.set(
                    firestore.collection("shareLinks").document(cleanOldToken),
                    com.example.util.KhataLinkHelper.buildShareLinkRevokeMap(FieldValue.serverTimestamp()),
                    SetOptions.merge()
                )
            }

            appendPrivateKhataSummaryToBatch(firestore, batch, customer)

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Save customer/shareLink error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Delete Customer from Firestore and revoke their shareLinks document in the same batch
    suspend fun deleteCustomer(id: String, shareToken: String = ""): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val now = System.currentTimeMillis()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("customers").document(id),
                mapOf(
                    "id" to id,
                    "isDeleted" to true,
                    "deletedAt" to now,
                    "updatedAt" to now
                ),
                SetOptions.merge()
            )
            val cleanToken = shareToken.trim()
            if (cleanToken.isNotBlank()) {
                batch.set(
                    firestore.collection("shareLinks").document(cleanToken),
                    com.example.util.KhataLinkHelper.buildShareLinkRevokeMap(FieldValue.serverTimestamp()),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete customer error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Atomically approve a web/customer payment claim, record payment ledger, mirror to public_ledger, and update balance
    suspend fun approvePaymentClaimAtomically(
        claim: PaymentClaim,
        confirmedBy: String,
        ledgerEntry: LedgerEntry,
        updatedCustomer: Customer,
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        onCashBalancesCommitted: ((CashBalancesEntity) -> Unit)? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val customerId = claim.customerId.trim()
        if (customerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing customer ID on payment claim"))
        }
        return try {
            val claimRef = firestore.collection("customers")
                .document(customerId)
                .collection("payment_claims")
                .document(claim.id)
            val claimMap = mapOf(
                "status" to "approved",
                "confirmedAt" to claim.confirmedAt,
                "confirmedBy" to confirmedBy,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val ledgerMap = ledgerEntryToMap(ledgerEntry)
            val claimMirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForPayment(
                entry = ledgerEntry,
                rawPaymentMode = com.example.data.model.PaymentModeRegistry.ID_UPI,
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            val publicMirrorMap = buildPublicLedgerEntryMap(ledgerEntry, claimMirrorDetails)
            val customerMap = customerToMap(updatedCustomer)

            if (cashLedgerEntries.isEmpty()) {
                val batch = firestore.batch()
                batch.set(claimRef, claimMap, SetOptions.merge())
                batch.set(firestore.collection("ledger_entries").document(ledgerEntry.id), ledgerMap, SetOptions.merge())
                batch.set(
                    firestore.collection("customers")
                        .document(updatedCustomer.id)
                        .collection("public_ledger")
                        .document(ledgerEntry.id),
                    publicMirrorMap,
                    SetOptions.merge()
                )
                batch.set(firestore.collection("customers").document(updatedCustomer.id), customerMap, SetOptions.merge())
                appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                appendPrivateKhataEntryToBatch(firestore, batch, ledgerEntry, claimMirrorDetails)
                batch.commit().await()
            } else {
                val summaryUids = getLinkedUidsForCustomer(updatedCustomer.id)
                val entryUids = if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(ledgerEntry)) {
                    getLinkedUidsForCustomer(ledgerEntry.partyId)
                } else {
                    emptySet()
                }
                val committedBalances = firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)

                    tx.set(claimRef, claimMap, SetOptions.merge())
                    tx.set(firestore.collection("ledger_entries").document(ledgerEntry.id), ledgerMap, SetOptions.merge())
                    tx.set(
                        firestore.collection("customers")
                            .document(updatedCustomer.id)
                            .collection("public_ledger")
                            .document(ledgerEntry.id),
                        publicMirrorMap,
                        SetOptions.merge()
                    )
                    tx.set(firestore.collection("customers").document(updatedCustomer.id), customerMap, SetOptions.merge())
                    if (summaryUids.isNotEmpty()) {
                        val summaryMap = buildPrivateKhataSummaryMap(updatedCustomer)
                        for (uid in summaryUids) {
                            tx.set(firestore.collection("khata_accounts").document(uid), summaryMap, SetOptions.merge())
                        }
                    }
                    if (entryUids.isNotEmpty()) {
                        val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(ledgerEntry, claimMirrorDetails)
                        for (uid in entryUids) {
                            tx.set(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(safeEntryId),
                                entryMap,
                                SetOptions.merge()
                            )
                        }
                    }

                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = confirmedBy
                    )
                }.await()
                committedBalances?.let { onCashBalancesCommitted?.invoke(it) }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Approve payment claim error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Reject a payment claim under customers/{customerId}/payment_claims/{claimId}
    suspend fun rejectPaymentClaim(
        claim: PaymentClaim,
        reason: String,
        rejectedBy: String,
        rejectedAt: Long
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val customerId = claim.customerId.trim()
        if (customerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing customer ID on payment claim"))
        }
        return try {
            firestore.collection("customers")
                .document(customerId)
                .collection("payment_claims")
                .document(claim.id)
                .set(
                    mapOf(
                        "status" to "rejected",
                        "rejectionReason" to reason,
                        "rejectedAt" to rejectedAt,
                        "rejectedBy" to rejectedBy,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Reject payment claim error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Push local Supplier
    suspend fun pushSupplier(supplier: Supplier): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = supplierToMap(supplier)
            firestore.collection("suppliers").document(supplier.id).set(map, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push supplier error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Delete Supplier from Firestore
    suspend fun deleteSupplier(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            firestore.collection("suppliers").document(id).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete supplier error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    // Push local Purchase + PurchaseItems in a single WriteBatch (no per-item sequential await loops)
    suspend fun pushPurchase(purchase: Purchase, items: List<PurchaseItem>): Result<Unit> {
        return pushPurchaseBundleAtomically(
            purchase = purchase,
            items = items
        )
    }

    /**
     * Commits an entire Supplier Purchase Bill bundle (purchase, purchase_items, updated products +
     * public_catalog mirrors, product_batches, supplier ledger_entries, and supplier balance) in
     * ONE Firestore WriteBatch (chunked safely at 450 ops if a bill is unusually large).
     * Intended to run strictly in the background after the local Room transaction has already committed.
     */
    suspend fun pushPurchaseBundleAtomically(
        purchase: Purchase,
        items: List<PurchaseItem>,
        updatedProducts: List<Product> = emptyList(),
        catalogMirrorIds: Set<String> = emptySet(),
        batches: List<ProductBatch> = emptyList(),
        ledgerEntries: List<LedgerEntry> = emptyList(),
        updatedSupplier: Supplier? = null,
        updatedSuppliers: List<Supplier> = emptyList(),
        deletedPurchaseItemIds: List<String> = emptyList(),
        deletedBatchIds: List<String> = emptyList(),
        deletedLedgerEntries: List<LedgerEntry> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = "",
        timeoutMs: Long = 15_000L
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batchOps = mutableListOf<com.google.firebase.firestore.WriteBatch.() -> Unit>()

            val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(
                raw = purchase.billPhotosJson,
                maxChars = TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS
            )
            val safePurchase = if (safePhotos == purchase.billPhotosJson) purchase else purchase.copy(billPhotosJson = safePhotos)
            val purchaseMap = purchaseToMap(safePurchase, items)
            batchOps.add {
                set(firestore.collection("purchases").document(safePurchase.id), purchaseMap, SetOptions.merge())
            }

            for (item in items) {
                if (item.id.isBlank()) continue
                val itemMap = purchaseItemToMap(item)
                batchOps.add {
                    set(firestore.collection("purchase_items").document(item.id), itemMap, SetOptions.merge())
                }
            }
            for (delItemId in deletedPurchaseItemIds) {
                if (delItemId.isBlank()) continue
                batchOps.add {
                    delete(firestore.collection("purchase_items").document(delItemId))
                }
            }

            val productsCol = firestore.collection("products")
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            for (product in updatedProducts) {
                if (product.id.isBlank()) continue
                val safeImage = TransferBatchPolicy.sanitizeInlineMediaForCloud(product.imageUri)
                val safeProd = if (safeImage == product.imageUri) product else product.copy(imageUri = safeImage)
                val prodMap = productToMap(safeProd)
                batchOps.add {
                    set(productsCol.document(safeProd.id), prodMap, SetOptions.merge())
                }
                if (safeProd.id in catalogMirrorIds) {
                    val catalogMap = com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                        product = safeProd,
                        updatedAtValue = FieldValue.serverTimestamp()
                    )
                    batchOps.add {
                        set(catalogCol.document(safeProd.id), catalogMap)
                    }
                }
            }

            for (batchRow in batches) {
                if (batchRow.id.isBlank()) continue
                val bMap = batchToMap(batchRow)
                batchOps.add {
                    set(firestore.collection("product_batches").document(batchRow.id), bMap, SetOptions.merge())
                }
            }
            for (delBatchId in deletedBatchIds) {
                if (delBatchId.isBlank()) continue
                batchOps.add {
                    delete(firestore.collection("product_batches").document(delBatchId))
                }
            }

            for (entry in ledgerEntries) {
                if (entry.id.isBlank()) continue
                val eMap = ledgerEntryToMap(entry)
                batchOps.add {
                    set(firestore.collection("ledger_entries").document(entry.id), eMap, SetOptions.merge())
                }
            }
            val nowMs = System.currentTimeMillis()
            for (delEntry in deletedLedgerEntries) {
                if (delEntry.id.isBlank()) continue
                batchOps.add {
                    set(
                        firestore.collection("ledger_entries").document(delEntry.id),
                        mapOf(
                            "id" to delEntry.id,
                            "isDeleted" to true,
                            "deletedAt" to (delEntry.deletedAt.takeIf { it > 0L } ?: nowMs),
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                }
            }

            val allSuppliersToPush = buildList {
                updatedSupplier?.let { add(it) }
                addAll(updatedSuppliers)
            }.filter { it.id.isNotBlank() }.distinctBy { it.id }

            for (sup in allSuppliersToPush) {
                val supMap = supplierToMap(sup)
                batchOps.add {
                    set(firestore.collection("suppliers").document(sup.id), supMap, SetOptions.merge())
                }
            }

            for (chunk in batchOps.chunked(450)) {
                val writeBatch = firestore.batch()
                chunk.forEach { applyOp -> writeBatch.applyOp() }
                withTimeout(timeoutMs) {
                    writeBatch.commit().await()
                }
            }
            if (cashLedgerEntries.isNotEmpty()) {
                val cashRes = withTimeout(timeoutMs) {
                    commitCashLedgerAndBalanceBatch(
                        entries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                }
                if (cashRes.isFailure) {
                    return Result.failure(cashRes.exceptionOrNull() ?: Exception("Cash ledger transaction failed"))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError("Push purchase batch error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Delete Purchase from Firestore
    suspend fun deletePurchase(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            firestore.collection("purchases").document(id).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete purchase error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a purchase document, its linked supplier ledger entries,
     * reverses any linked `cash_ledger` entries in an idempotent transaction,
     * and updates the supplier's recalculated balance.
     */
    suspend fun deletePurchaseWithLedgerAtomically(
        purchaseId: String,
        linkedLedgerEntries: List<LedgerEntry>,
        updatedSupplier: Supplier?,
        cashLedgerReversals: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = "",
        deletedPurchaseItemIds: List<String> = emptyList()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val now = System.currentTimeMillis()
            val validItemIds = deletedPurchaseItemIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (cashLedgerReversals.isEmpty()) {
                val batch = firestore.batch()
                batch.delete(firestore.collection("purchases").document(purchaseId))
                for (itemId in validItemIds) {
                    batch.delete(firestore.collection("purchase_items").document(itemId))
                }
                for (entry in linkedLedgerEntries) {
                    batch.set(
                        firestore.collection("ledger_entries").document(entry.id),
                        mapOf(
                            "id" to entry.id,
                            "isDeleted" to true,
                            "deletedAt" to now,
                            "updatedAt" to now
                        ),
                        SetOptions.merge()
                    )
                }
                if (updatedSupplier != null) {
                    batch.set(
                        firestore.collection("suppliers").document(updatedSupplier.id),
                        supplierToMap(updatedSupplier),
                        SetOptions.merge()
                    )
                }
                batch.commit().await()
            } else {
                firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                    tx.delete(firestore.collection("purchases").document(purchaseId))
                    for (itemId in validItemIds) {
                        tx.delete(firestore.collection("purchase_items").document(itemId))
                    }
                    for (entry in linkedLedgerEntries) {
                        tx.set(
                            firestore.collection("ledger_entries").document(entry.id),
                            mapOf(
                                "id" to entry.id,
                                "isDeleted" to true,
                                "deletedAt" to now,
                                "updatedAt" to now
                            ),
                            SetOptions.merge()
                        )
                    }
                    if (updatedSupplier != null) {
                        tx.set(
                            firestore.collection("suppliers").document(updatedSupplier.id),
                            supplierToMap(updatedSupplier),
                            SetOptions.merge()
                        )
                    }
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete purchase with ledger error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Push local Expense (optionally paired atomically with cash_ledger & cash_balances in a Firestore transaction)
    suspend fun pushExpense(
        expense: Expense,
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = ""
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = expenseToMap(expense)
            if (cashLedgerEntries.isEmpty()) {
                firestore.collection("expenses").document(expense.id).set(map, SetOptions.merge()).await()
            } else {
                firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                    tx.set(firestore.collection("expenses").document(expense.id), map, SetOptions.merge())
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push expense error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(
        id: String,
        cashLedgerReversals: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = ""
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            if (cashLedgerReversals.isEmpty()) {
                firestore.collection("expenses").document(id).delete().await()
            } else {
                firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                    tx.delete(firestore.collection("expenses").document(id))
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    // Push local Ledger Entry (and mirror customer entries to customers/{id}/public_ledger in same batch)
    suspend fun pushLedgerEntry(
        entry: LedgerEntry,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = ledgerEntryToMap(entry)
            val batch = firestore.batch()
            batch.set(
                firestore.collection("ledger_entries").document(entry.id),
                map,
                SetOptions.merge()
            )
            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                batch.set(
                    firestore.collection("customers")
                        .document(entry.partyId)
                        .collection("public_ledger")
                        .document(entry.id),
                    buildPublicLedgerEntryMap(entry, mirrorDetails),
                    SetOptions.merge()
                )
                appendPrivateKhataEntryToBatch(firestore, batch, entry, mirrorDetails)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push ledger entry error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates customer balance, writes `ledger_entries/{id}`, mirrors
     * `customers/{id}/public_ledger/{id}`, and (ONLY for linked customers) mirrors
     * `khata_accounts/{uid}` + `khata_accounts/{uid}/entries/{id}` in one WriteBatch.
     */
    suspend fun commitCustomerLedgerAndBalanceAtomically(
        updatedCustomer: Customer,
        entry: LedgerEntry,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null,
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = ""
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val custMap = customerToMap(updatedCustomer)
            val ledgerMap = ledgerEntryToMap(entry)
            val isCustomerEntry = com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)
            val publicMap = if (isCustomerEntry) buildPublicLedgerEntryMap(entry, mirrorDetails) else emptyMap()

            if (cashLedgerEntries.isEmpty()) {
                val batch = firestore.batch()
                batch.set(firestore.collection("customers").document(updatedCustomer.id), custMap, SetOptions.merge())
                appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
                batch.set(firestore.collection("ledger_entries").document(entry.id), ledgerMap, SetOptions.merge())
                if (isCustomerEntry) {
                    batch.set(
                        firestore.collection("customers")
                            .document(entry.partyId)
                            .collection("public_ledger")
                            .document(entry.id),
                        publicMap,
                        SetOptions.merge()
                    )
                    appendPrivateKhataEntryToBatch(firestore, batch, entry, mirrorDetails)
                }
                batch.commit().await()
            } else {
                val summaryUids = getLinkedUidsForCustomer(updatedCustomer.id)
                val entryUids = if (isCustomerEntry) getLinkedUidsForCustomer(entry.partyId) else emptySet()
                firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)

                    tx.set(firestore.collection("customers").document(updatedCustomer.id), custMap, SetOptions.merge())
                    if (summaryUids.isNotEmpty()) {
                        val summaryMap = buildPrivateKhataSummaryMap(updatedCustomer)
                        for (uid in summaryUids) {
                            tx.set(firestore.collection("khata_accounts").document(uid), summaryMap, SetOptions.merge())
                        }
                    }
                    tx.set(firestore.collection("ledger_entries").document(entry.id), ledgerMap, SetOptions.merge())
                    if (isCustomerEntry) {
                        tx.set(
                            firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            publicMap,
                            SetOptions.merge()
                        )
                        if (entryUids.isNotEmpty()) {
                            val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(entry, mirrorDetails)
                            for (uid in entryUids) {
                                tx.set(
                                    firestore.collection("khata_accounts")
                                        .document(uid)
                                        .collection("entries")
                                        .document(safeEntryId),
                                    entryMap,
                                    SetOptions.merge()
                                )
                            }
                        }
                    }

                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic customer ledger commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates supplier balance and writes `ledger_entries/{id}` in a single WriteBatch.
     */
    suspend fun commitSupplierLedgerAndBalanceAtomically(
        updatedSupplier: Supplier,
        entry: LedgerEntry,
        linkedPurchase: Purchase? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("suppliers").document(updatedSupplier.id),
                supplierToMap(updatedSupplier),
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("ledger_entries").document(entry.id),
                ledgerEntryToMap(entry),
                SetOptions.merge()
            )
            if (linkedPurchase != null && linkedPurchase.id.isNotBlank()) {
                val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(
                    raw = linkedPurchase.billPhotosJson,
                    maxChars = TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS
                )
                val safePurchase = if (safePhotos == linkedPurchase.billPhotosJson) {
                    linkedPurchase
                } else {
                    linkedPurchase.copy(billPhotosJson = safePhotos)
                }
                batch.set(
                    firestore.collection("purchases").document(safePurchase.id),
                    purchaseToMap(safePurchase),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic supplier ledger commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Commits repaired supplier purchase ledger entries (upserts + duplicate deletions) and
     * recalculated supplier balances in chunked Firestore WriteBatches.
     */
    suspend fun commitSupplierLedgerRepairBatch(
        entriesToUpsert: List<LedgerEntry>,
        entriesToDelete: List<LedgerEntry>,
        updatedSuppliers: List<Supplier>
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val ops = mutableListOf<com.google.firebase.firestore.WriteBatch.() -> Unit>()
            for (entry in entriesToUpsert) {
                val map = ledgerEntryToMap(entry)
                ops.add {
                    set(firestore.collection("ledger_entries").document(entry.id), map, SetOptions.merge())
                }
            }
            val now = System.currentTimeMillis()
            for (entry in entriesToDelete) {
                ops.add {
                    set(
                        firestore.collection("ledger_entries").document(entry.id),
                        mapOf(
                            "id" to entry.id,
                            "isDeleted" to true,
                            "deletedAt" to now,
                            "updatedAt" to now
                        ),
                        SetOptions.merge()
                    )
                }
            }
            for (supplier in updatedSuppliers) {
                val map = supplierToMap(supplier)
                ops.add {
                    set(firestore.collection("suppliers").document(supplier.id), map, SetOptions.merge())
                }
            }
            for (chunk in ops.chunked(400)) {
                val batch = firestore.batch()
                chunk.forEach { applyOp -> batch.applyOp() }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Supplier ledger repair sync error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a ledger entry, removes its `public_ledger` mirror (if customer),
     * and updates the customer's or supplier's balance in a single Firestore WriteBatch.
     */
    suspend fun deleteLedgerEntryAtomically(
        entry: LedgerEntry,
        updatedCustomer: Customer?,
        updatedSupplier: Supplier? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val now = System.currentTimeMillis()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("ledger_entries").document(entry.id),
                mapOf(
                    "id" to entry.id,
                    "isDeleted" to true,
                    "deletedAt" to now,
                    "updatedAt" to now
                ),
                SetOptions.merge()
            )
            if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                batch.delete(
                    firestore.collection("customers")
                        .document(entry.partyId)
                        .collection("public_ledger")
                        .document(entry.id)
                )
                appendPrivateKhataEntryDeleteToBatch(firestore, batch, entry.partyId, entry.id)
            }
            if (updatedCustomer != null) {
                batch.set(
                    firestore.collection("customers").document(updatedCustomer.id),
                    customerToMap(updatedCustomer),
                    SetOptions.merge()
                )
                appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
            }
            if (updatedSupplier != null) {
                batch.set(
                    firestore.collection("suppliers").document(updatedSupplier.id),
                    supplierToMap(updatedSupplier),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Delete ledger entry error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Push local StockOut
    suspend fun pushStockOut(entry: StockOutEntry): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = stockOutToMap(entry)
            firestore.collection("stock_out_entries").document(entry.id).set(map, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push stock out error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically reduces product stock, writes the stock movement record, and writes the optional
     * linked expense / owner's drawing entry in a single Firestore WriteBatch.
     */
    suspend fun commitStockOutAtomically(
        updatedProduct: Product,
        entry: StockOutEntry,
        linkedExpense: Expense?,
        mirrorCatalog: Boolean = false
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("products").document(updatedProduct.id),
                productToMap(updatedProduct),
                SetOptions.merge()
            )
            if (mirrorCatalog && updatedProduct.id.isNotBlank()) {
                batch.set(
                    firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                        .document(updatedProduct.id),
                    com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                        product = updatedProduct,
                        updatedAtValue = FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                firestore.collection("stock_out_entries").document(entry.id),
                stockOutToMap(entry),
                SetOptions.merge()
            )
            if (linkedExpense != null) {
                batch.set(
                    firestore.collection("expenses").document(linkedExpense.id),
                    expenseToMap(linkedExpense),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic stock-out commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically reverses a stock-out: restores product stock, deletes the stock movement record,
     * and deletes the linked expense entry in a single Firestore WriteBatch.
     */
    suspend fun undoStockOutAtomically(
        restoredProduct: Product?,
        stockMovementId: String,
        expenseId: String,
        mirrorCatalog: Boolean = false
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            if (restoredProduct != null) {
                batch.set(
                    firestore.collection("products").document(restoredProduct.id),
                    productToMap(restoredProduct),
                    SetOptions.merge()
                )
                if (mirrorCatalog && restoredProduct.id.isNotBlank()) {
                    batch.set(
                        firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                            .document(restoredProduct.id),
                        com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                            product = restoredProduct,
                            updatedAtValue = FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            if (stockMovementId.isNotBlank()) {
                batch.delete(firestore.collection("stock_out_entries").document(stockMovementId))
            }
            if (expenseId.isNotBlank()) {
                batch.delete(firestore.collection("expenses").document(expenseId))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic undo stock-out error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun pushStoreSettings(
        storeName: String,
        proprietor: String,
        phone: String,
        address: String,
        upiId: String,
        onlineOrderingEnabled: Boolean,
        homeDeliveryEnabled: Boolean,
        deliveryChargeEnabled: Boolean? = null,
        deliveryChargePaise: Long? = null,
        freeDeliveryAbovePaise: Long? = null,
        storeNameBn: String? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val cleanUpiVpa = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(upiId)
            val map = linkedMapOf<String, Any>(
                "storeName" to storeName.trim(),
                "proprietor" to proprietor.trim(),
                "phone" to phone.trim(),
                "address" to address.trim(),
                "upiVpa" to cleanUpiVpa,
                "upiId" to cleanUpiVpa,
                "onlineOrderingEnabled" to onlineOrderingEnabled,
                "homeDeliveryEnabled" to homeDeliveryEnabled,
                "updatedAt" to System.currentTimeMillis()
            )
            if (!storeNameBn.isNullOrBlank()) {
                map["storeNameBn"] = storeNameBn.trim()
            }
            if (deliveryChargeEnabled != null) {
                map["deliveryChargeEnabled"] = deliveryChargeEnabled
            }
            if (deliveryChargePaise != null) {
                map["deliveryChargePaise"] = deliveryChargePaise.coerceAtLeast(0L)
            }
            if (freeDeliveryAbovePaise != null) {
                map["freeDeliveryAbovePaise"] = freeDeliveryAbovePaise.coerceAtLeast(0L)
            }
            // Primary canonical document (`store_settings/main_store_profile`)
            firestore.collection("store_settings")
                .document("main_store_profile")
                .set(map, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Merges delivery charge settings (paise integers + enabled flag + updatedAt) into
     * `store_settings/main_store_profile` so the public web store reads them live.
     */
    suspend fun pushDeliveryChargeSettings(
        deliveryChargeEnabled: Boolean,
        deliveryChargePaise: Long,
        freeDeliveryAbovePaise: Long
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = mapOf(
                "deliveryChargeEnabled" to deliveryChargeEnabled,
                "deliveryChargePaise" to deliveryChargePaise.coerceAtLeast(0L),
                "freeDeliveryAbovePaise" to freeDeliveryAbovePaise.coerceAtLeast(0L),
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("store_settings")
                .document("main_store_profile")
                .set(map, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Publishes a single merge flag to `store_settings/main_store_profile` once the store tablet
     * finishes migrating local data to `(default)` so phones unlock live balance/new-sale sync
     * while keeping `PhoneOldRecordGuard` active for old pre-migration IDs.
     */
    suspend fun pushDefaultDbMigrationCompleted(
        completedAtMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = mapOf(
                "defaultDbMigrationCompleted" to true,
                "defaultDbMigrationCompletedAtMs" to completedAtMs,
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("store_settings")
                .document("main_store_profile")
                .set(map, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun fetchDefaultDbMigrationCompletedFlag(): Result<Boolean> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val snap = firestore.collection("store_settings")
                .document("main_store_profile")
                .getDocumentTracked(appContext, "store_settings/main_store_profile", Source.SERVER)
            Result.success(snap.getBoolean("defaultDbMigrationCompleted") == true)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushProductCategories(
        categories: List<String>,
        customized: Boolean,
        timeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val cleanList = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(categories)
            val map = mapOf(
                "productCategories" to cleanList,
                "categoriesCustomized" to customized,
                "updatedAt" to System.currentTimeMillis()
            )
            withTimeout(timeoutMs) {
                firestore.collection("store_settings")
                    .document("main_store_profile")
                    .set(map, SetOptions.merge())
                    .await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Product categories sync timed out after ${timeoutMs / 1000}s"
            Log.w(TAG, msg, e)
            DataSyncManager.recordError(msg, e.stackTraceToString(), e)
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push categories error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Persists custom payment modes + historical behavior mapping inside the single canonical
     * `store_settings/main_store_profile` document so all counter devices stay in sync with
     * one Firestore write and zero additional listeners.
     */
    suspend fun pushPaymentModes(
        modes: List<com.example.data.model.PaymentModeOption>,
        behaviorHistory: Map<String, String>,
        timeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val normalized = com.example.data.model.PaymentModeRegistry.normalizeModes(modes)
            val mergedHistory = com.example.data.model.PaymentModeRegistry.buildUpdatedBehaviorHistory(
                existing = behaviorHistory,
                modes = normalized
            )
            val map = mapOf(
                "customPaymentModes" to com.example.data.model.PaymentModeRegistry.toFirestoreCustomList(normalized),
                "paymentModeBehaviorHistory" to mergedHistory,
                "updatedAt" to System.currentTimeMillis()
            )
            withTimeout(timeoutMs) {
                firestore.collection("store_settings")
                    .document("main_store_profile")
                    .set(map, SetOptions.merge())
                    .await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Payment modes sync timed out after ${timeoutMs / 1000}s"
            Log.w(TAG, msg, e)
            DataSyncManager.recordError(msg, e.stackTraceToString(), e)
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push payment modes error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun pushShop2Profile(
        shop2Name: String,
        shop2Phone: String,
        timeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = mapOf(
                "shop2Name" to shop2Name.trim().take(120),
                "shop2Phone" to shop2Phone.trim().take(40),
                "updatedAt" to System.currentTimeMillis()
            )
            withTimeout(timeoutMs) {
                firestore.collection("store_settings")
                    .document("main_store_profile")
                    .set(map, SetOptions.merge())
                    .await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Shop 2 profile sync timed out after ${timeoutMs / 1000}s"
            Log.w(TAG, msg, e)
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Atomically appends reviewed old supplier refund candidate IDs to
     * `store_settings/main_store_profile` using `FieldValue.arrayUnion` so all devices hide
     * the warning without changing any supplier balance, Galla, Money Overview, or ledger entry.
     */
    suspend fun pushReviewedOldSupplierRefundIds(
        idsToAdd: Set<String>,
        timeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS
    ): Result<Unit> {
        val cleanIds = idsToAdd.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(Unit)
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = mapOf(
                "reviewedOldSupplierRefundIds" to FieldValue.arrayUnion(*cleanIds.toTypedArray()),
                "updatedAt" to System.currentTimeMillis()
            )
            withTimeout(timeoutMs) {
                firestore.collection("store_settings")
                    .document("main_store_profile")
                    .set(map, SetOptions.merge())
                    .await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Reviewed old refunds sync timed out after ${timeoutMs / 1000}s"
            Log.w(TAG, msg, e)
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Streams the saved store profile (storeName, address, phone, upiVpa) from Firestore.
     * `upiVpa` is read STRICTLY ONLY from `store_settings/main_store_profile` (never from legacy docs)
     * and validated via [com.example.util.UpiQrUrlBuilder.isValidUpiVpa].
     */
    fun streamStoreSettings(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<StoreSettingsProfile> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "store_settings", restartReason)
        val listener: ListenerRegistration = firestore.collection("store_settings")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Store settings snapshot listener error: ${error.message}")
                    if (handleListenerError("StoreSettings", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Store settings snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "store_settings",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("store_settings", snapshot, hasServerSnapshot)
                }
                val docs = snapshot?.documents.orEmpty()
                if (docs.isEmpty()) {
                    trySend(
                        StoreSettingsProfile(
                            isFromCache = snapshot?.metadata?.isFromCache ?: true,
                            isEmptyRemoteSnapshot = true
                        )
                    )
                    return@addSnapshotListener
                }

                val preferredIds = listOf(
                    "main_store_profile",
                    "store_config",
                    "profile",
                    "store_profile",
                    "default",
                    "settings",
                    "main"
                )
                val orderedDocs = docs.sortedBy { doc ->
                    val idx = preferredIds.indexOf(doc.id.lowercase(Locale.ROOT))
                    if (idx >= 0) idx else preferredIds.size
                }
                val mainProfileDoc = docs.firstOrNull {
                    it.id.equals("main_store_profile", ignoreCase = true)
                }

                fun firstNonBlank(keys: List<String>): String {
                    for (doc in orderedDocs) {
                        for (k in keys) {
                            val v = doc.getString(k)?.trim()
                            if (!v.isNullOrBlank()) return v
                        }
                    }
                    return ""
                }

                // Read upiVpa STRICTLY ONLY from store_settings/main_store_profile — never fall back to store_config or placeholders
                val upiKeys = listOf("upiVpa", "upi_vpa", "upiId", "upi_id", "vpa")
                val resolvedUpiVpa = mainProfileDoc?.let { doc ->
                    upiKeys.firstNotNullOfOrNull { k ->
                        val candidate = doc.getString(k)?.trim()
                        if (!candidate.isNullOrBlank() && com.example.util.UpiQrUrlBuilder.isValidUpiVpa(candidate)) {
                            candidate
                        } else {
                            null
                        }
                    }
                }.orEmpty()

                val storeNameBnKeys = listOf(
                    "storeNameBn",
                    "store_name_bn",
                    "shopNameBn",
                    "shop_name_bn",
                    "nameBn",
                    "name_bn",
                    "bengaliStoreName",
                    "bengali_store_name",
                    "bengaliName",
                    "bengali_name"
                )
                val resolvedStoreNameBn = mainProfileDoc?.let { doc ->
                    storeNameBnKeys.firstNotNullOfOrNull { k ->
                        doc.getString(k)?.trim()?.takeIf { it.isNotBlank() }
                    }
                }.orEmpty().ifBlank { firstNonBlank(storeNameBnKeys) }

                val wipeEpoch = (mainProfileDoc?.get("dataWipeEpoch") as? Number)?.toLong() ?: 0L
                val wipeId = mainProfileDoc?.getString("dataWipeId")?.trim().orEmpty()
                val isFromCache = snapshot?.metadata?.isFromCache ?: true
                if (!isFromCache && wipeEpoch > lastSeenRemoteWipeEpoch) {
                    lastSeenRemoteWipeEpoch = wipeEpoch
                }
                val hasCategoriesList = mainProfileDoc?.contains("productCategories") == true
                val hasCategoriesCustomized = mainProfileDoc?.contains("categoriesCustomized") == true
                val hasCategoriesMetadata = hasCategoriesList || hasCategoriesCustomized
                val rawCategories = (mainProfileDoc?.get("productCategories") as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .orEmpty()
                val parsedCategories = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(rawCategories)
                val parsedCustomized = mainProfileDoc?.getBoolean("categoriesCustomized") ?: hasCategoriesList

                val hasPaymentModesMetadata = mainProfileDoc?.contains("customPaymentModes") == true ||
                    mainProfileDoc?.contains("paymentModeBehaviorHistory") == true
                val parsedPaymentModes = com.example.data.model.PaymentModeRegistry.fromFirestoreCustomList(
                    mainProfileDoc?.get("customPaymentModes") as? List<*>
                )
                val parsedBehaviorHistory = com.example.data.model.PaymentModeRegistry.fromFirestoreBehaviorHistory(
                    mainProfileDoc?.get("paymentModeBehaviorHistory")
                )

                val parsedDeliveryEnabled = if (mainProfileDoc?.contains("deliveryChargeEnabled") == true) {
                    mainProfileDoc.getBoolean("deliveryChargeEnabled")
                } else null
                val parsedDeliveryChargePaise = (mainProfileDoc?.get("deliveryChargePaise") as? Number)?.toLong()?.coerceAtLeast(0L)
                val parsedFreeDeliveryAbovePaise = (mainProfileDoc?.get("freeDeliveryAbovePaise") as? Number)?.toLong()?.coerceAtLeast(0L)
                val hasShop2Metadata = mainProfileDoc?.contains("shop2Name") == true ||
                    mainProfileDoc?.contains("shop2Phone") == true
                val parsedShop2Name = mainProfileDoc?.getString("shop2Name")?.trim().orEmpty()
                val parsedShop2Phone = mainProfileDoc?.getString("shop2Phone")?.trim().orEmpty()
                val hasReviewedOldRefundsMetadata =
                    mainProfileDoc?.contains("reviewedOldSupplierRefundIds") == true
                val parsedReviewedOldRefundIds =
                    (mainProfileDoc?.get("reviewedOldSupplierRefundIds") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?.toSet()
                        .orEmpty()
                val parsedDefaultDbMigrationCompleted =
                    mainProfileDoc?.getBoolean("defaultDbMigrationCompleted") == true
                val parsedDefaultDbMigrationCompletedAtMs =
                    (mainProfileDoc?.get("defaultDbMigrationCompletedAtMs") as? Number)?.toLong() ?: 0L

                val profile = StoreSettingsProfile(
                    storeName = firstNonBlank(listOf("storeName", "store_name", "shopName", "shop_name", "name")),
                    storeNameBn = resolvedStoreNameBn,
                    address = firstNonBlank(listOf("address", "storeAddress", "store_address", "shopAddress", "shop_address")),
                    phone = firstNonBlank(listOf("phone", "storePhone", "store_phone", "shopPhone", "shop_phone", "mobile", "phoneNumber", "phone_number")),
                    upiVpa = resolvedUpiVpa,
                    dataWipeEpoch = wipeEpoch,
                    dataWipeId = wipeId,
                    isFromCache = isFromCache,
                    productCategories = parsedCategories,
                    categoriesCustomized = parsedCustomized,
                    hasCategoriesMetadata = hasCategoriesMetadata,
                    paymentModes = parsedPaymentModes,
                    paymentModeBehaviorHistory = parsedBehaviorHistory,
                    hasPaymentModesMetadata = hasPaymentModesMetadata,
                    deliveryChargeEnabled = parsedDeliveryEnabled,
                    deliveryChargePaise = parsedDeliveryChargePaise,
                    freeDeliveryAbovePaise = parsedFreeDeliveryAbovePaise,
                    shop2Name = parsedShop2Name,
                    shop2Phone = parsedShop2Phone,
                    hasShop2Metadata = hasShop2Metadata,
                    reviewedOldSupplierRefundIds = parsedReviewedOldRefundIds,
                    hasReviewedOldSupplierRefundsMetadata = hasReviewedOldRefundsMetadata,
                    defaultDbMigrationCompleted = parsedDefaultDbMigrationCompleted,
                    defaultDbMigrationCompletedAtMs = parsedDefaultDbMigrationCompletedAtMs
                )
                trySend(profile)
            }

        awaitClose { listener.remove() }
    }

    fun getConnectedProjectId(): String = FirestoreProvider.getConnectedProjectId()

    fun getConnectedDatabaseId(): String = FirestoreProvider.resolveDatabaseId(appContext)

    suspend fun ensureNetworkEnabled() {
        val firestore = db ?: return
        try {
            firestore.enableNetwork().await()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "enableNetwork() warning: ${e.message}")
        }
    }

    suspend fun fetchCloudServerDiagnostics(
        localProducts: Int,
        localBatches: Int,
        localCustomers: Int,
        localSales: Int,
        bypassQuotaPause: Boolean = false
    ): CloudServerDiagnostics {
        val projectId = getConnectedProjectId()
        val databaseId = getConnectedDatabaseId()
        val tokenClaims = runCatching {
            // Avoid force-refreshing Firebase Auth ID tokens on every dialog open
            com.example.data.auth.AuthManager.getInstance(appContext).inspectCurrentTokenClaims(forceRefresh = false)
        }.getOrDefault(com.example.data.auth.AuthManager.AuthTokenClaims())

        val quotaState = QuotaCircuitBreaker.currentState(appContext)
        if (!bypassQuotaPause && quotaState.isQuotaPaused) {
            val appCheckDiag = runCatching {
                com.example.util.probeAppCheckDiagnostics(appContext, forceRefresh = false)
            }.getOrNull()
            val friendly = com.example.util.FirestoreSyncErrorHelper.classifyMessage(
                quotaState.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
            return CloudServerDiagnostics(
                projectId = projectId,
                databaseId = databaseId,
                localProducts = localProducts,
                localBatches = localBatches,
                localCustomers = localCustomers,
                localSales = localSales,
                checkedAtMs = System.currentTimeMillis(),
                errorMessage = friendly.messageEn,
                rawServerError = quotaState.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded.",
                failingOperation = "QuotaCircuitBreaker (paused until daily reset)",
                authEmail = tokenClaims.email,
                authUid = tokenClaims.uid,
                emailVerified = tokenClaims.emailVerified,
                signInProvider = tokenClaims.signInProvider,
                buildVariant = appCheckDiag?.buildVariant ?: "",
                appCheckProvider = appCheckDiag?.providerName ?: "",
                appCheckStatus = appCheckDiag?.statusSummary ?: "",
                appCheckDebugToken = appCheckDiag?.localDebugToken,
                appCheckFailed = appCheckDiag != null && !appCheckDiag.isTokenValid,
                isQuotaPaused = true,
                quotaPausedUntilMs = quotaState.pausedUntilMillis
            )
        }

        val firestore = db ?: run {
            val appCheckDiag = runCatching {
                com.example.util.probeAppCheckDiagnostics(appContext, forceRefresh = false)
            }.getOrNull()
            return CloudServerDiagnostics(
                projectId = projectId,
                databaseId = databaseId,
                localProducts = localProducts,
                localBatches = localBatches,
                localCustomers = localCustomers,
                localSales = localSales,
                errorMessage = "Sign in with the Store Owner Google account and connect to internet to check Firebase server counts.",
                rawServerError = "Firestore instance unavailable (FirebaseAuth.currentUser is null or FirebaseApp not initialized).",
                failingOperation = "FirestoreProvider.getDatabase",
                authEmail = tokenClaims.email,
                authUid = tokenClaims.uid,
                emailVerified = tokenClaims.emailVerified,
                signInProvider = tokenClaims.signInProvider,
                buildVariant = appCheckDiag?.buildVariant ?: "",
                appCheckProvider = appCheckDiag?.providerName ?: "",
                appCheckStatus = appCheckDiag?.statusSummary ?: "",
                appCheckDebugToken = appCheckDiag?.localDebugToken,
                appCheckFailed = appCheckDiag != null && !appCheckDiag.isTokenValid
            )
        }

        val currentOp = java.util.concurrent.atomic.AtomicReference("enableNetwork()")
        var appCheckDiag: com.example.util.AppCheckDiagnosticsResult? = null
        return try {
            val counts = coroutineScope {
                // Probe App Check in parallel with cached 403/429 backoff so it never delays Firestore counts.
                val appCheckDeferred = async {
                    runCatching {
                        com.example.util.probeAppCheckDiagnostics(appContext, forceRefresh = false)
                    }.getOrNull()
                }
                ensureNetworkEnabled()

                val productsDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("products").count().getCountTracked(appContext, "products.count", AggregateSource.SERVER).count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("products.count()")
                        throw e
                    }
                }
                val batchesDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("product_batches").count().getCountTracked(appContext, "product_batches.count", AggregateSource.SERVER).count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("product_batches.count()")
                        throw e
                    }
                }
                val customersDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("customers").count().getCountTracked(appContext, "customers.count", AggregateSource.SERVER).count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("customers.count()")
                        throw e
                    }
                }
                val salesDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("sales").count().getCountTracked(appContext, "sales.count", AggregateSource.SERVER).count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("sales.count()")
                        throw e
                    }
                }

                val productsCount = productsDeferred.await()
                val batchesCount = batchesDeferred.await()
                val customersCount = customersDeferred.await()
                val salesCount = salesDeferred.await()
                appCheckDiag = appCheckDeferred.await()
                intArrayOf(productsCount, batchesCount, customersCount, salesCount)
            }

            if (bypassQuotaPause && quotaState.isQuotaPaused) {
                QuotaCircuitBreaker.clearQuotaPause(appContext)
            }
            CloudServerDiagnostics(
                projectId = projectId,
                databaseId = databaseId,
                cloudProducts = counts[0],
                cloudBatches = counts[1],
                cloudCustomers = counts[2],
                cloudSales = counts[3],
                localProducts = localProducts,
                localBatches = localBatches,
                localCustomers = localCustomers,
                localSales = localSales,
                checkedAtMs = System.currentTimeMillis(),
                errorMessage = null,
                rawServerError = null,
                failingOperation = null,
                authEmail = tokenClaims.email,
                authUid = tokenClaims.uid,
                emailVerified = tokenClaims.emailVerified,
                signInProvider = tokenClaims.signInProvider,
                buildVariant = appCheckDiag?.buildVariant ?: "",
                appCheckProvider = appCheckDiag?.providerName ?: "",
                appCheckStatus = appCheckDiag?.statusSummary ?: "",
                appCheckDebugToken = appCheckDiag?.localDebugToken,
                appCheckFailed = appCheckDiag != null && !appCheckDiag!!.isTokenValid,
                isQuotaPaused = false,
                quotaPausedUntilMs = 0L
            )
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (appCheckDiag == null) {
                appCheckDiag = runCatching {
                    com.example.util.probeAppCheckDiagnostics(appContext, forceRefresh = false)
                }.getOrNull()
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            val rawServerError = if (e is FirebaseFirestoreException) {
                val msg = e.message?.trim().orEmpty()
                if (msg.startsWith(e.code.name, ignoreCase = true)) msg else "${e.code.name}: $msg"
            } else {
                com.example.util.FirestoreSyncErrorHelper.extractUniqueCauseSummary(e)
                    .ifBlank { e.javaClass.simpleName }
            }
            val isHardQuota = QuotaResetCalculator.isHardQuotaExhaustedThrowable(e) ||
                QuotaResetCalculator.isHardQuotaExhaustedError(rawServerError)
            var pausedUntil = 0L
            if (isHardQuota) {
                val tripped = QuotaCircuitBreaker.tripOnQuotaError(appContext, rawServerError)
                pausedUntil = tripped.pausedUntilMillis
            }
            val failedOp = currentOp.get()
            Log.w(TAG, "fetchCloudServerDiagnostics failed at $failedOp: $rawServerError")
            CloudServerDiagnostics(
                projectId = projectId,
                databaseId = databaseId,
                localProducts = localProducts,
                localBatches = localBatches,
                localCustomers = localCustomers,
                localSales = localSales,
                checkedAtMs = System.currentTimeMillis(),
                errorMessage = friendly.messageEn,
                rawServerError = rawServerError,
                failingOperation = failedOp,
                authEmail = tokenClaims.email,
                authUid = tokenClaims.uid,
                emailVerified = tokenClaims.emailVerified,
                signInProvider = tokenClaims.signInProvider,
                buildVariant = appCheckDiag?.buildVariant ?: "",
                appCheckProvider = appCheckDiag?.providerName ?: "",
                appCheckStatus = appCheckDiag?.statusSummary ?: "",
                appCheckDebugToken = appCheckDiag?.localDebugToken,
                appCheckFailed = appCheckDiag != null && !appCheckDiag!!.isTokenValid,
                isQuotaPaused = isHardQuota,
                quotaPausedUntilMs = pausedUntil
            )
        }
    }

    suspend fun fetchProductsFromServer(): Result<List<Product>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("products").getQueryTracked(appContext, "products", Source.SERVER)
            recordProductServerClockFromDocs(snap.documents, isFromCache = false)
            Result.success(snap.documents.mapNotNull { docToProduct(it)?.takeIf { prod -> !prod.isDeleted } })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchProductsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[products] $rawMsg", e))
        }
    }

    suspend fun fetchBatchesFromServer(): Result<List<ProductBatch>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("product_batches").getQueryTracked(appContext, "product_batches", Source.SERVER)
            Result.success(snap.documents.mapNotNull { docToBatch(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchBatchesFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[product_batches] $rawMsg", e))
        }
    }

    suspend fun fetchCustomersFromServer(): Result<List<Customer>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("customers").getQueryTracked(appContext, "customers", Source.SERVER)
            Result.success(snap.documents.mapNotNull { docToCustomer(it)?.takeIf { cust -> !cust.isDeleted } })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchCustomersFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[customers] $rawMsg", e))
        }
    }

    suspend fun fetchSuppliersFromServer(): Result<List<Supplier>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("suppliers").getQueryTracked(appContext, "suppliers", Source.SERVER)
            Result.success(snap.documents.mapNotNull { docToSupplier(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchSuppliersFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[suppliers] $rawMsg", e))
        }
    }

    suspend fun fetchExpensesFromServer(): Result<List<Expense>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("expenses").getQueryTracked(appContext, "expenses", Source.SERVER)
            Result.success(snap.documents.mapNotNull { docToExpense(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchExpensesFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[expenses] $rawMsg", e))
        }
    }

    suspend fun fetchSalesWithItemsFromServer(
        sinceMillis: Long? = null,
        maxDocs: Int = 200
    ): Result<Pair<List<Sale>, List<SaleItem>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val base = firestore.collection("sales")
            val query = if (sinceMillis != null) {
                base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            } else {
                base.orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            }
            val snap = query.getQueryTracked(appContext, "sales", Source.SERVER)
            val salesList = mutableListOf<Sale>()
            val embeddedItems = mutableListOf<SaleItem>()
            for (doc in snap.documents) {
                docToSale(doc)?.let { sale ->
                    salesList.add(sale)
                    if (!sale.isDeleted) {
                        embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                    }
                }
            }
            // Only fetch legacy sale_items by exact saleId chunks (never scan entire sale_items collection).
            val saleIdsWithEmbedded = embeddedItems.map { it.saleId }.toSet()
            val missingSaleIds = salesList.filter { !it.isDeleted }.map { it.id }.filter { it !in saleIdsWithEmbedded }
            val allItems = if (missingSaleIds.isNotEmpty()) {
                val extraItems = fetchSaleItemsForSaleIds(missingSaleIds).getOrDefault(emptyList())
                val existingIds = embeddedItems.map { it.id }.toMutableSet()
                val combined = embeddedItems.toMutableList()
                for (item in extraItems) {
                    if (existingIds.add(item.id)) combined.add(item)
                }
                combined
            } else {
                embeddedItems
            }
            Result.success(salesList to allItems)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchSalesWithItemsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[sales] $rawMsg", e))
        }
    }

    /**
     * Cursor-paginated full pull of `sales` (with embedded items + chunked legacy `sale_items`
     * lookup only when missing) so "Pull from Cloud" retrieves every bill rather than capping at 200.
     */
    suspend fun fetchAllSalesWithItemsFromServer(
        sinceMillis: Long? = null,
        pageSize: Int = 300,
        maxPages: Int = 25
    ): Result<PaginatedSalesPullResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val allSales = mutableListOf<Sale>()
            val embeddedItems = mutableListOf<SaleItem>()
            val observedUpdatedAtMs = mutableListOf<Long>()
            val seenSaleIds = HashSet<String>()
            var lastDoc: DocumentSnapshot? = null
            var pagesFetched = 0
            var reachedEnd = false

            while (pagesFetched < maxPages) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val base = firestore.collection("sales")
                var query: Query = if (sinceMillis != null) {
                    base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                        .orderBy("datetime", Query.Direction.DESCENDING)
                } else {
                    base.orderBy("datetime", Query.Direction.DESCENDING)
                }
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = query
                    .limit(pageSize.toLong())
                    .getQueryTracked(appContext, "sales", Source.SERVER)
                pagesFetched++
                val docs = snap.documents
                if (docs.isEmpty()) {
                    reachedEnd = true
                    break
                }
                for (doc in docs) {
                    val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                    if (updatedAt > 0L) observedUpdatedAtMs.add(updatedAt)
                    docToSale(doc)?.let { sale ->
                        if (seenSaleIds.add(sale.id)) {
                            allSales.add(sale)
                            if (!sale.isDeleted) {
                                embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                            }
                        }
                    }
                }
                lastDoc = docs.last()
                if (docs.size < pageSize) {
                    reachedEnd = true
                    break
                }
                // Gentle inter-page pause on Spark to avoid burst throttling
                delay(40L)
            }

            val saleIdsWithEmbedded = embeddedItems.map { it.saleId }.toSet()
            val missingSaleIds = allSales
                .filter { !it.isDeleted }
                .map { it.id }
                .filter { it !in saleIdsWithEmbedded }
            val allItems = if (missingSaleIds.isNotEmpty() && !QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                val extraItems = fetchSaleItemsForSaleIds(missingSaleIds).getOrDefault(emptyList())
                val existingIds = embeddedItems.map { it.id }.toMutableSet()
                val combined = embeddedItems.toMutableList()
                for (item in extraItems) {
                    if (existingIds.add(item.id)) combined.add(item)
                }
                combined
            } else {
                embeddedItems
            }

            Result.success(
                PaginatedSalesPullResult(
                    sales = allSales,
                    items = allItems,
                    observedUpdatedAtMs = observedUpdatedAtMs,
                    isComplete = reachedEnd,
                    pagesFetched = pagesFetched
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchAllSalesWithItemsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[sales] $rawMsg", e))
        }
    }

    /**
     * Read-only paginated scan of `(default)` `sales` document IDs and `datetime` timestamps
     * (separating active vs `isDeleted == true` bills) so companion phones can compare local
     * completed bills against the cloud accurately without altering any local or cloud data.
     */
    suspend fun fetchSaleIdsAndTimestampsFromServer(
        sinceMillis: Long? = null,
        pageSize: Int = 300,
        maxPages: Int = 25
    ): Result<Pair<Map<String, Long>, Set<String>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val activeMap = LinkedHashMap<String, Long>()
            val deletedIds = LinkedHashSet<String>()
            var lastDoc: DocumentSnapshot? = null
            var pagesFetched = 0

            while (pagesFetched < maxPages) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val base = firestore.collection("sales")
                var query: Query = if (sinceMillis != null) {
                    base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                        .orderBy("datetime", Query.Direction.DESCENDING)
                } else {
                    base.orderBy("datetime", Query.Direction.DESCENDING)
                }
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = fetchQueryPageWithTransientRetry(
                    collectionLabel = "sales",
                    query = query.limit(pageSize.toLong())
                )
                pagesFetched++
                val docs = snap.documents
                if (docs.isEmpty()) break
                for (doc in docs) {
                    val isDel = doc.getBoolean("isDeleted") == true
                    if (isDel) {
                        deletedIds.add(doc.id)
                    } else {
                        val dt = (doc.get("datetime") as? Number)?.toLong() ?: 0L
                        activeMap[doc.id] = dt
                    }
                }
                lastDoc = docs.last()
                if (docs.size < pageSize) break
                delay(40L)
            }
            Result.success(activeMap to deletedIds)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchSaleIdsAndTimestampsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[sales] $rawMsg", e))
        }
    }

    private suspend fun fetchQueryPageWithTransientRetry(
        collectionLabel: String,
        query: Query
    ): com.google.firebase.firestore.QuerySnapshot {
        return try {
            query.getQueryTracked(appContext, collectionLabel, Source.SERVER)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (!isTransientServerFetchError(e)) throw e
            Log.w(TAG, "Transient [$collectionLabel] page fetch error; retrying once after backoff: ${e.message}")
            ensureNetworkEnabled()
            delay(450L)
            query.getQueryTracked(appContext, collectionLabel, Source.SERVER)
        }
    }

    private fun isTransientServerFetchError(e: Exception): Boolean {
        if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) return false
        val code = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code
        if (code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAUTHENTICATED ||
            code == com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
            code == com.google.firebase.firestore.FirebaseFirestoreException.Code.INVALID_ARGUMENT
        ) {
            return false
        }
        if (code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE ||
            code == com.google.firebase.firestore.FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
        ) {
            return true
        }
        val msg = (e.message ?: "").lowercase()
        return msg.contains("failed to get documents from server") ||
            msg.contains("offline") ||
            msg.contains("unavailable") ||
            msg.contains("deadline") ||
            msg.contains("timed out")
    }

    /**
     * Uploads a single verified-missing completed sale (with embedded line items and any
     * absent linked ledger / cash-ledger rows) without touching stock or cash totals.
     * Returns `true` if uploaded, or `false` if the bill already existed or was soft-deleted on server.
     */
    suspend fun pushVerifiedMissingSaleBundle(
        sale: Sale,
        items: List<SaleItem>,
        ledgerEntries: List<LedgerEntry> = emptyList(),
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedCustomer: Customer? = null
    ): Result<Boolean> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val saleRef = firestore.collection("sales").document(sale.id)
            val existingSale = saleRef.getDocumentTracked(appContext, "sales/${sale.id}", Source.SERVER)
            if (existingSale.exists()) {
                return Result.success(false)
            }

            val batch = firestore.batch()
            batch.set(saleRef, saleToMap(sale, items), SetOptions.merge())

            val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            var hasCustomerLedger = false
            for (entry in ledgerEntries) {
                val ref = firestore.collection("ledger_entries").document(entry.id)
                val existing = ref.getDocumentTracked(appContext, "ledger_entries/${entry.id}", Source.SERVER)
                if (!existing.exists()) {
                    batch.set(ref, ledgerEntryToMap(entry), SetOptions.merge())
                }
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                    hasCustomerLedger = true
                    val mirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForEntry(
                        entry = entry,
                        linkedSale = sale,
                        saleItems = items,
                        configuredPaymentModes = configuredModes
                    )
                    batch.set(
                        firestore.collection("customers")
                            .document(entry.partyId)
                            .collection("public_ledger")
                            .document(entry.id),
                        buildPublicLedgerEntryMap(entry, mirrorDetails),
                        SetOptions.merge()
                    )
                    appendPrivateKhataEntryToBatch(firestore, batch, entry, mirrorDetails)
                }
            }
            if (updatedCustomer != null && hasCustomerLedger) {
                batch.set(
                    firestore.collection("customers").document(updatedCustomer.id),
                    customerToMap(updatedCustomer),
                    SetOptions.merge()
                )
                appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
            }
            for (cashEntry in cashLedgerEntries) {
                val ref = firestore.collection("cash_ledger").document(cashEntry.id)
                val existing = ref.getDocumentTracked(appContext, "cash_ledger/${cashEntry.id}", Source.SERVER)
                if (!existing.exists()) {
                    batch.set(ref, cashLedgerEntryToMap(cashEntry), SetOptions.merge())
                }
            }

            batch.commit().await()
            Result.success(true)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Result.failure(IllegalStateException("[sales/${sale.id}] $rawMsg", e))
        }
    }

    suspend fun fetchHeldBillsWithItemsFromServer(): Result<List<Pair<Sale, List<SaleItem>>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("held_bills")
                .orderBy("datetime", Query.Direction.DESCENDING)
                .getQueryTracked(appContext, "held_bills", Source.SERVER)
            val list = snap.documents.mapNotNull { doc ->
                FirestoreDocMappers.docToHeldBillWithItems(doc)?.let { (sale, items) ->
                    sale.copy(needsSync = false) to items
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchHeldBillsWithItemsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[held_bills] $rawMsg", e))
        }
    }

    suspend fun fetchSaleReturnsWithItemsFromServer(
        sinceMillis: Long? = null,
        maxDocs: Int = 200
    ): Result<Pair<List<SaleReturn>, List<ReturnItem>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val base = firestore.collection("sales_returns")
            val query = if (sinceMillis != null) {
                base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            } else {
                base.orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            }
            val snap = query.getQueryTracked(appContext, "sales_returns", Source.SERVER)
            val returnsList = mutableListOf<SaleReturn>()
            val embeddedItems = mutableListOf<ReturnItem>()
            for (doc in snap.documents) {
                docToSaleReturn(doc)?.let { ret ->
                    returnsList.add(ret)
                    embeddedItems.addAll(extractEmbeddedReturnItems(doc, ret.id))
                }
            }
            val returnIdsWithEmbedded = embeddedItems.map { it.returnId }.toSet()
            val missingReturnIds = returnsList.map { it.id }.filter { it !in returnIdsWithEmbedded }
            val allItems = if (missingReturnIds.isNotEmpty()) {
                val extraItems = fetchReturnItemsForReturnIds(missingReturnIds).getOrDefault(emptyList())
                val existingIds = embeddedItems.map { it.id }.toMutableSet()
                val combined = embeddedItems.toMutableList()
                for (item in extraItems) {
                    if (existingIds.add(item.id)) combined.add(item)
                }
                combined
            } else {
                embeddedItems
            }
            Result.success(returnsList to allItems)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchSaleReturnsWithItemsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[sales_returns] $rawMsg", e))
        }
    }

    data class LedgerPullResult(
        val active: List<LedgerEntry> = emptyList(),
        val deletedIds: Set<String> = emptySet(),
        val observedUpdatedAtMs: List<Long> = emptyList(),
        val isComplete: Boolean = true
    )

    /**
     * Paginated full server pull of `ledger_entries`, returning both active rows and
     * soft-deleted tombstones so Supplier live balances (To Pay) and Failed SMS counts
     * reconcile accurately across phone and tablet.
     */
    suspend fun fetchAllLedgerEntriesWithDeletionsFromServer(
        sinceMillis: Long? = null,
        pageSize: Int = 300,
        maxPages: Int = 50
    ): Result<LedgerPullResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val activeList = ArrayList<LedgerEntry>()
            val deletedIds = LinkedHashSet<String>()
            val observedUpdatedAtMs = ArrayList<Long>()
            var lastDoc: DocumentSnapshot? = null
            var pagesFetched = 0
            var reachedEnd = false

            while (pagesFetched < maxPages) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val base = firestore.collection("ledger_entries")
                var query: Query = if (sinceMillis != null) {
                    base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                        .orderBy("datetime", Query.Direction.DESCENDING)
                } else {
                    base.orderBy("datetime", Query.Direction.DESCENDING)
                }
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = fetchQueryPageWithTransientRetry(
                    collectionLabel = "ledger_entries",
                    query = query.limit(pageSize.toLong())
                )
                pagesFetched++
                val docs = snap.documents
                if (docs.isEmpty()) {
                    reachedEnd = true
                    break
                }
                for (doc in docs) {
                    val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                    if (updatedAt > 0L) {
                        observedUpdatedAtMs.add(updatedAt)
                    }
                    val entry = docToLedgerEntry(doc) ?: continue
                    if (entry.isDeleted) {
                        deletedIds.add(entry.id)
                    } else {
                        activeList.add(entry)
                    }
                }
                lastDoc = docs.last()
                if (docs.size < pageSize) {
                    reachedEnd = true
                    break
                }
                delay(40L)
            }
            Result.success(
                LedgerPullResult(
                    active = activeList,
                    deletedIds = deletedIds,
                    observedUpdatedAtMs = observedUpdatedAtMs,
                    isComplete = reachedEnd
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchAllLedgerEntriesWithDeletionsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[ledger_entries] $rawMsg", e))
        }
    }

    suspend fun fetchLedgerEntriesFromServer(
        sinceMillis: Long? = null,
        maxDocs: Int = 300
    ): Result<List<LedgerEntry>> {
        val pageSize = maxDocs.coerceIn(50, 500)
        return fetchAllLedgerEntriesWithDeletionsFromServer(
            sinceMillis = sinceMillis,
            pageSize = pageSize,
            maxPages = 50
        ).map { it.active }
    }

    /**
     * Checks exact existence of a list of specific `ledger_entries` document IDs on the server
     * (low Spark read cost: 1 read per pending phone entry instead of scanning the collection).
     */
    suspend fun checkLedgerEntryIdsOnServer(
        entryIds: Collection<String>
    ): Result<Pair<Set<String>, Set<String>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val activeIds = LinkedHashSet<String>()
            val deletedIds = LinkedHashSet<String>()
            for (rawId in entryIds) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val id = rawId.trim()
                if (id.isEmpty()) continue
                val snap = firestore.collection("ledger_entries")
                    .document(id)
                    .getDocumentTracked(appContext, "ledger_entries/$id", Source.SERVER)
                if (snap.exists()) {
                    if (snap.getBoolean("isDeleted") == true) {
                        deletedIds.add(id)
                    } else {
                        activeIds.add(id)
                    }
                }
            }
            Result.success(activeIds to deletedIds)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "checkLedgerEntryIdsOnServer failed: $rawMsg")
            Result.failure(IllegalStateException("[ledger_entries] $rawMsg", e))
        }
    }

    /**
     * Paginated `Source.SERVER` scan of all `ledger_entries` document IDs (active + soft-deleted)
     * ordered by document ID (no composite index required). Used strictly on demand when the user
     * taps Check Cloud in Khata or runs safe Phone Upload to Cloud.
     */
    suspend fun fetchAllLedgerEntryIdsFromServer(
        pageSize: Int = 500,
        maxPages: Int = 60
    ): Result<Pair<Set<String>, Set<String>>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val activeIds = LinkedHashSet<String>()
            val deletedIds = LinkedHashSet<String>()
            var lastDoc: DocumentSnapshot? = null
            var pagesFetched = 0

            while (pagesFetched < maxPages) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                var query: Query = firestore.collection("ledger_entries")
                    .orderBy(com.google.firebase.firestore.FieldPath.documentId())
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = fetchQueryPageWithTransientRetry(
                    collectionLabel = "ledger_entries",
                    query = query.limit(pageSize.toLong())
                )
                pagesFetched++
                val docs = snap.documents
                if (docs.isEmpty()) break
                for (doc in docs) {
                    val id = doc.id.trim()
                    if (id.isEmpty()) continue
                    if (doc.getBoolean("isDeleted") == true) {
                        deletedIds.add(id)
                    } else {
                        activeIds.add(id)
                    }
                }
                if (docs.size < pageSize) break
                lastDoc = docs.last()
                delay(40L)
            }
            Result.success(activeIds to deletedIds)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchAllLedgerEntryIdsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[ledger_entries] $rawMsg", e))
        }
    }

    /**
     * Uploads a single verified-missing phone-entered customer or supplier ledger entry together
     * with its recalculated parent party balance. Checks exact doc ID on server first so it
     * can never duplicate an existing entry or resurrect a soft-deleted entry.
     */
    suspend fun pushVerifiedKhataLedgerBundle(
        entry: LedgerEntry,
        updatedCustomer: Customer? = null,
        updatedSupplier: Supplier? = null,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ): Result<Boolean> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val ledgerRef = firestore.collection("ledger_entries").document(entry.id)
            val existing = ledgerRef.getDocumentTracked(appContext, "ledger_entries/${entry.id}", Source.SERVER)
            val isCustomerEntry = com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)
            val publicRef = if (isCustomerEntry) {
                firestore.collection("customers")
                    .document(entry.partyId)
                    .collection("public_ledger")
                    .document(entry.id)
            } else null
            val needsPublicRepair = if (publicRef != null) {
                val existingPublic = publicRef.getDocumentTracked(
                    appContext,
                    "customers/${entry.partyId}/public_ledger/${entry.id}",
                    Source.SERVER
                )
                !existingPublic.exists() || existingPublic.getBoolean("isDeleted") == true
            } else false

            if (existing.exists() && !needsPublicRepair) {
                return Result.success(false)
            }

            val batch = firestore.batch()
            if (!existing.exists()) {
                batch.set(ledgerRef, ledgerEntryToMap(entry), SetOptions.merge())
            }
            if (updatedCustomer != null) {
                batch.set(
                    firestore.collection("customers").document(updatedCustomer.id),
                    customerToMap(updatedCustomer),
                    SetOptions.merge()
                )
                appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
            }
            if (isCustomerEntry && publicRef != null) {
                val publicMap = buildPublicLedgerEntryMap(entry, mirrorDetails)
                batch.set(publicRef, publicMap, SetOptions.merge())
                appendPrivateKhataEntryToBatch(firestore, batch, entry, mirrorDetails)
            }
            if (updatedSupplier != null && !existing.exists()) {
                batch.set(
                    firestore.collection("suppliers").document(updatedSupplier.id),
                    supplierToMap(updatedSupplier),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(true)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "pushVerifiedKhataLedgerBundle(${entry.id}) failed: $rawMsg")
            Result.failure(IllegalStateException("[ledger_entries] $rawMsg", e))
        }
    }

    suspend fun fetchStockOutsFromServer(
        sinceMillis: Long? = null,
        maxDocs: Int = 200
    ): Result<List<StockOutEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val base = firestore.collection("stock_out_entries")
            val query = if (sinceMillis != null) {
                base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            } else {
                base.orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            }
            val snap = query.getQueryTracked(appContext, "stock_out_entries", Source.SERVER)
            Result.success(snap.documents.mapNotNull { docToStockOut(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchStockOutsFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[stock_out_entries] $rawMsg", e))
        }
    }

    suspend fun fetchRemoteDataWipeEpochFromServer(): Result<Long> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val doc = firestore.collection("store_settings")
                .document("main_store_profile")
                .getDocumentTracked(appContext, "store_settings/main_store_profile", Source.SERVER)
            val epoch = if (doc.exists()) {
                (doc.get("dataWipeEpoch") as? Number)?.toLong() ?: 0L
            } else {
                0L
            }
            Result.success(epoch)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchRemoteDataWipeEpochFromServer failed: $rawMsg")
            Result.failure(IllegalStateException("[store_settings] $rawMsg", e))
        }
    }

    /**
     * Copies past customer ledger entries into each customer's individual
     * `customers/{customerId}/public_ledger/{entryId}` subcollection in safe batches (max 400 ops).
     * Original ledger_entries documents remain completely untouched.
     */
    suspend fun backfillPublicKhataHistory(
        entries: List<LedgerEntry>,
        mirrorDetailsByEntryId: Map<String, com.example.util.KhataMirrorDetails> = emptyMap()
    ): Result<BackfillResult> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val customerEntries = entries.filter {
            !it.isDeleted && com.example.util.KhataLinkHelper.isCustomerLedgerEntry(it)
        }
        if (customerEntries.isEmpty()) {
            return Result.success(BackfillResult(totalEntries = 0, customersProcessed = 0, batchesCommitted = 0))
        }

        return try {
            val customerIds = customerEntries.map { it.partyId }.distinct()
            val chunks = customerEntries.chunked(400)
            var committed = 0
            val migratedAt = System.currentTimeMillis()

            for (chunk in chunks) {
                val batch = firestore.batch()
                for (entry in chunk) {
                    val docRef = firestore
                        .collection("customers")
                        .document(entry.partyId)
                        .collection("public_ledger")
                        .document(entry.id)
                    val payload = buildPublicLedgerEntryMap(entry, mirrorDetailsByEntryId[entry.id]) + mapOf(
                        "migratedAt" to migratedAt,
                        "source" to "admin_backfill"
                    )
                    batch.set(docRef, payload, SetOptions.merge())
                }
                batch.commit().await()
                committed++
            }

            DataSyncManager.recordSuccess(
                "Backfilled ${customerEntries.size} entries for ${customerIds.size} customers into public_ledger"
            )
            Result.success(
                BackfillResult(
                    totalEntries = customerEntries.size,
                    customersProcessed = customerIds.size,
                    batchesCommitted = committed
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Backfill failed",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "customers/public_ledger",
                operation = "backfill"
            )
            Result.failure(e)
        }
    }

    /**
     * Resumable quota-safe backfill for compact item details on existing customer Khata mirrors.
     * Writes to `customers/{id}/public_ledger/{entryId}` AND any linked `khata_accounts/{uid}/entries/{entryId}`
     * using SetOptions.merge() in batches of <= 350 ops.
     * Returns the exact number of Firestore document writes committed.
     */
    suspend fun backfillKhataEntryDetailsBatch(
        entriesWithDetails: List<Pair<LedgerEntry, com.example.util.KhataMirrorDetails>>
    ): Result<Int> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        if (entriesWithDetails.isEmpty()) return Result.success(0)
        return try {
            val ops = mutableListOf<WriteBatch.() -> Unit>()
            for ((entry, details) in entriesWithDetails) {
                if (!com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) continue
                val publicPayload = buildPublicLedgerEntryMap(entry, details)
                ops.add {
                    set(
                        firestore.collection("customers")
                            .document(entry.partyId)
                            .collection("public_ledger")
                            .document(entry.id),
                        publicPayload,
                        SetOptions.merge()
                    )
                }
                val uids = getLinkedUidsForCustomer(entry.partyId)
                if (uids.isNotEmpty()) {
                    val (safeEntryId, privatePayload) = buildPrivateKhataEntryPair(entry, details)
                    for (uid in uids) {
                        ops.add {
                            set(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(safeEntryId),
                                privatePayload,
                                SetOptions.merge()
                            )
                        }
                    }
                }
            }
            for (chunk in ops.chunked(350)) {
                val batch = firestore.batch()
                chunk.forEach { applyOp -> batch.applyOp() }
                batch.commit().await()
            }
            Result.success(ops.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Khata item backfill failed",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "customers/public_ledger, khata_accounts",
                operation = "backfill"
            )
            Result.failure(e)
        }
    }

    /**
     * Fetches the authoritative document summary map for `customers/{customerId}/public_ledger`
     * from Firestore server so per-customer share/save reconciliation can repair missing entries
     * and strip locally deleted tombstones without touching unrelated devices' entries.
     */
    suspend fun fetchCustomerPublicLedgerDocsFromServer(
        customerId: String
    ): Result<Map<String, com.example.util.PublicLedgerCloudDoc>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return Result.success(emptyMap())
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("customers")
                .document(cleanId)
                .collection("public_ledger")
                .getQueryTracked(appContext, "customers/$cleanId/public_ledger", Source.SERVER)

            val map = LinkedHashMap<String, com.example.util.PublicLedgerCloudDoc>(snap.documents.size)
            for (doc in snap.documents) {
                val data = doc.data ?: continue
                val id = data["id"]?.toString()?.trim()?.ifBlank { doc.id } ?: doc.id
                val rawItems = data["items"] as? List<*>
                val hasMirror = (rawItems != null && rawItems.isNotEmpty()) ||
                    data["billNo"]?.toString()?.isNotBlank() == true ||
                    data["subtotal"] != null ||
                    data["total"] != null ||
                    data["paymentMode"]?.toString()?.isNotBlank() == true
                map[id] = com.example.util.PublicLedgerCloudDoc(
                    id = id,
                    amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
                    type = data["type"]?.toString().orEmpty(),
                    datetime = extractTimestampMillis(data["datetime"]) ?: 0L,
                    note = data["note"]?.toString().orEmpty(),
                    referenceId = data["referenceId"]?.toString().orEmpty(),
                    isDeleted = data["isDeleted"] as? Boolean ?: false,
                    hasMirrorDetails = hasMirror
                )
            }
            Result.success(map)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            Log.w(TAG, "fetchCustomerPublicLedgerDocsFromServer($cleanId) failed: $rawMsg")
            Result.failure(e)
        }
    }

    /**
     * Applies reconciled `public_ledger` upserts, tombstone deletions, linked `khata_accounts`
     * entry mirrors, and optional customer balance alignment in <= 350-op batches.
     */
    suspend fun applyCustomerPublicKhataReconcileBatch(
        customerId: String,
        updatedCustomerForBalance: Customer?,
        entriesToUpsert: List<LedgerEntry>,
        mirrorDetailsByEntryId: Map<String, com.example.util.KhataMirrorDetails>,
        entryIdsToDelete: Set<String>
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return Result.success(0)
        return try {
            ensureNetworkEnabled()
            val ops = mutableListOf<WriteBatch.() -> Unit>()
            val linkedUids = getLinkedUidsForCustomer(cleanId)

            for (entry in entriesToUpsert) {
                val details = mirrorDetailsByEntryId[entry.id]
                val publicPayload = buildPublicLedgerEntryMap(entry, details)
                ops.add {
                    set(
                        firestore.collection("customers")
                            .document(cleanId)
                            .collection("public_ledger")
                            .document(entry.id),
                        publicPayload,
                        SetOptions.merge()
                    )
                }
                if (linkedUids.isNotEmpty()) {
                    val (safeEntryId, privatePayload) = buildPrivateKhataEntryPair(entry, details)
                    for (uid in linkedUids) {
                        ops.add {
                            set(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(safeEntryId),
                                privatePayload,
                                SetOptions.merge()
                            )
                        }
                    }
                }
            }

            for (delId in entryIdsToDelete) {
                if (delId.isBlank()) continue
                ops.add {
                    delete(
                        firestore.collection("customers")
                            .document(cleanId)
                            .collection("public_ledger")
                            .document(delId)
                    )
                }
                if (linkedUids.isNotEmpty()) {
                    val safeDelId = com.example.util.KhataLinkHelper.sanitizeFirestoreDocId(delId)
                    for (uid in linkedUids) {
                        ops.add {
                            delete(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(safeDelId)
                            )
                        }
                    }
                }
            }

            if (updatedCustomerForBalance != null) {
                val custMap = customerToMap(updatedCustomerForBalance)
                ops.add {
                    set(
                        firestore.collection("customers").document(updatedCustomerForBalance.id),
                        custMap,
                        SetOptions.merge()
                    )
                }
                if (linkedUids.isNotEmpty()) {
                    val summaryMap = buildPrivateKhataSummaryMap(updatedCustomerForBalance)
                    for (uid in linkedUids) {
                        ops.add {
                            set(
                                firestore.collection("khata_accounts").document(uid),
                                summaryMap,
                                SetOptions.merge()
                            )
                        }
                    }
                }
            }

            if (ops.isEmpty()) return Result.success(0)
            for (chunk in ops.chunked(350)) {
                val batch = firestore.batch()
                chunk.forEach { applyOp -> batch.applyOp() }
                batch.commit().await()
            }
            Result.success(ops.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            DataSyncManager.recordError(
                errorMsg = rawMsg,
                details = e.stackTraceToString(),
                error = e,
                collectionName = "customers/public_ledger, khata_accounts",
                operation = "reconcile_public_khata"
            )
            Result.failure(e)
        }
    }

    /**
     * One-time idempotent publisher for `public_catalog/{productId}`.
     * Writes every product by its productId in batches using strict safe field allowlist,
     * and persists any upgraded compressed `imageUri` fields back to `products/{productId}`.
     */
    suspend fun publishOnlineCatalog(
        products: List<Product>,
        upgradedProductIds: Set<String> = emptySet(),
        failedPhotoCount: Int = 0,
        hiddenProductNames: List<String> = emptyList(),
        unreadablePhotoProductNames: List<String> = emptyList(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<com.example.util.PublishCatalogResult> {
        val firestore = db ?: return Result.failure(
            Exception("Cannot publish online catalog: not signed in or Firestore not initialized")
        )
        val validProducts = products.filter { it.id.isNotBlank() }.distinctBy { it.id }
        val total = validProducts.size
        val nowMs = System.currentTimeMillis()
        val visibleCount = com.example.util.OnlineCatalogPublisher.countVisibleProducts(validProducts)
        val hiddenCount = (total - visibleCount).coerceAtLeast(0)
        val photosSyncedCount = com.example.util.OnlineCatalogPublisher.countWebReadyPhotos(validProducts)

        if (validProducts.isEmpty()) {
            onProgress(0, 0)
            return Result.success(
                com.example.util.PublishCatalogResult(
                    publishedCount = 0,
                    visibleCount = 0,
                    hiddenCount = 0,
                    batchesCommitted = 0,
                    publishedAtMs = nowMs,
                    photosSyncedCount = 0,
                    photosUpgradedCount = 0,
                    photosFailedCount = 0,
                    hiddenProductNames = emptyList(),
                    unreadablePhotoProductNames = emptyList()
                )
            )
        }

        return try {
            val productsCol = firestore.collection("products")
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            var done = 0
            var committedBatches = 0
            var batch = firestore.batch()
            var opsInBatch = 0
            var bytesInBatch = 0
            var pendingProductsInBatch = 0

            suspend fun flushBatch() {
                if (opsInBatch > 0) {
                    batch.commit().await()
                    committedBatches++
                    done += pendingProductsInBatch
                    onProgress(done, total)
                    batch = firestore.batch()
                    opsInBatch = 0
                    bytesInBatch = 0
                    pendingProductsInBatch = 0
                }
            }

            for (product in validProducts) {
                val shouldUpgradeProductDoc = product.id in upgradedProductIds
                val neededOps = if (shouldUpgradeProductDoc) 2 else 1
                val catalogBytes = com.example.util.OnlineCatalogPublisher.estimateCatalogPayloadBytes(product)
                val productUpgradeBytes = if (shouldUpgradeProductDoc) (256 + product.imageUri.length) else 0
                val neededBytes = catalogBytes + productUpgradeBytes

                if (opsInBatch > 0 && (
                        opsInBatch + neededOps > com.example.util.OnlineCatalogPublisher.BATCH_SIZE ||
                            bytesInBatch + neededBytes > com.example.util.OnlineCatalogPublisher.MAX_BATCH_PAYLOAD_BYTES
                        )
                ) {
                    flushBatch()
                }

                if (shouldUpgradeProductDoc) {
                    batch.set(
                        productsCol.document(product.id),
                        mapOf("imageUri" to product.imageUri),
                        SetOptions.merge()
                    )
                    opsInBatch++
                    bytesInBatch += productUpgradeBytes
                }

                val payload = com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                    product = product,
                    updatedAtValue = FieldValue.serverTimestamp()
                )
                batch.set(catalogCol.document(product.id), payload)
                opsInBatch++
                bytesInBatch += catalogBytes
                pendingProductsInBatch++
            }
            flushBatch()

            // Verify live server catalog state (no cache) so Settings reports true web storefront readiness
            var cloudVerified = false
            var cloudTotalCount = 0
            var cloudVisibleCount = 0
            var cloudPhotoCount = 0
            try {
                val serverSnap = catalogCol.getQueryTracked(
                    appContext,
                    com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG,
                    Source.SERVER
                )
                cloudVerified = true
                cloudTotalCount = serverSnap.size()
                for (doc in serverSnap.documents) {
                    val isVisible = doc.getBoolean("visible") == true
                    if (isVisible) {
                        cloudVisibleCount++
                        val rawImg = listOf("imageUrl", "imageUri", "photoUrl", "photoUri", "image")
                            .firstNotNullOfOrNull { key ->
                                doc.getString(key)?.trim()?.takeIf { it.isNotEmpty() }
                            }
                        if (com.example.util.OnlineCatalogPublisher.sanitizePublicImageUrl(rawImg).isNotEmpty()) {
                            cloudPhotoCount++
                        }
                    }
                }
            } catch (verifyErr: Exception) {
                Log.w(TAG, "Post-publish server verification warning: ${verifyErr.message}")
            }

            DataSyncManager.recordSuccess(
                "Published $total products ($photosSyncedCount with photos) to public_catalog ($committedBatches batch)"
            )
            Result.success(
                com.example.util.PublishCatalogResult(
                    publishedCount = total,
                    visibleCount = visibleCount,
                    hiddenCount = hiddenCount,
                    batchesCommitted = committedBatches,
                    publishedAtMs = nowMs,
                    photosSyncedCount = photosSyncedCount,
                    photosUpgradedCount = upgradedProductIds.size,
                    photosFailedCount = failedPhotoCount,
                    cloudVerified = cloudVerified,
                    cloudTotalCount = cloudTotalCount,
                    cloudVisibleCount = cloudVisibleCount,
                    cloudPhotoCount = cloudPhotoCount,
                    hiddenProductNames = hiddenProductNames,
                    unreadablePhotoProductNames = unreadablePhotoProductNames
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Publish online catalog failed",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "public_catalog",
                operation = "publish"
            )
            Result.failure(e)
        }
    }

    suspend fun enableOnlineVisibilityForProducts(products: List<Product>): Result<Int> {
        val firestore = db ?: return Result.failure(
            Exception("Cannot update online visibility: not signed in or Firestore not initialized")
        )
        val validProducts = products.filter { it.id.isNotBlank() }.distinctBy { it.id }
        if (validProducts.isEmpty()) return Result.success(0)

        return try {
            val productsCol = firestore.collection("products")
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            var batch = firestore.batch()
            var opsInBatch = 0
            var bytesInBatch = 0

            suspend fun flush() {
                if (opsInBatch > 0) {
                    batch.commit().await()
                    batch = firestore.batch()
                    opsInBatch = 0
                    bytesInBatch = 0
                }
            }

            for (raw in validProducts) {
                val visibleProduct = raw.copy(isOnlineVisible = true)
                val catalogBytes = com.example.util.OnlineCatalogPublisher.estimateCatalogPayloadBytes(visibleProduct)
                val neededBytes = catalogBytes + 128
                if (opsInBatch > 0 && (
                        opsInBatch + 2 > com.example.util.OnlineCatalogPublisher.BATCH_SIZE ||
                            bytesInBatch + neededBytes > com.example.util.OnlineCatalogPublisher.MAX_BATCH_PAYLOAD_BYTES
                        )
                ) {
                    flush()
                }
                batch.set(
                    productsCol.document(visibleProduct.id),
                    mapOf(
                        "isOnlineVisible" to true,
                        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs(),
                        "serverUpdatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                val catalogPayload = com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                    product = visibleProduct,
                    updatedAtValue = FieldValue.serverTimestamp()
                )
                batch.set(catalogCol.document(visibleProduct.id), catalogPayload)
                opsInBatch += 2
                bytesInBatch += neededBytes
            }
            flush()
            Result.success(validProducts.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Enable online visibility failed",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "products, public_catalog",
                operation = "publish"
            )
            Result.failure(e)
        }
    }

    suspend fun pushCloudBackupSnapshot(
        backupId: String,
        storeName: String,
        accountEmail: String,
        folderName: String,
        payloadJson: String
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val now = System.currentTimeMillis()
            val rawSizeBytes = payloadJson.toByteArray(Charsets.UTF_8).size.toLong()
            val compressedChunks = com.example.util.BackupExporter.compressJsonToGzipBase64Chunks(payloadJson)
            val firstChunk = compressedChunks.firstOrNull().orEmpty()

            if (compressedChunks.size > 1) {
                for (idx in 1 until compressedChunks.size) {
                    val chunkDocId = "${backupId}_chunk_$idx"
                    val chunkPayload = mapOf(
                        "backupId" to backupId,
                        "chunkIndex" to idx,
                        "chunkData" to compressedChunks[idx],
                        "createdAt" to now
                    )
                    firestore.collection("cloud_backup_snapshots")
                        .document(chunkDocId)
                        .set(chunkPayload, SetOptions.merge())
                        .await()
                }
            }

            val payload = mapOf(
                "id" to backupId,
                "storeName" to storeName,
                "accountEmail" to accountEmail,
                "folderName" to folderName,
                "createdAt" to now,
                "sizeBytes" to rawSizeBytes,
                "compression" to "GZIP_BASE64",
                "chunkCount" to compressedChunks.size,
                "payloadGzipBase64" to firstChunk
            )
            firestore.collection("cloud_backups").document(backupId).set(payload, SetOptions.merge()).await()
            DataSyncManager.clearError()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCloudBackupSnapshots(limitCount: Long = 10L): Result<List<CloudBackupSnapshotInfo>> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val snap = firestore.collection("cloud_backups")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount)
                .getQueryTracked(appContext, "cloud_backups")
            val list = mutableListOf<CloudBackupSnapshotInfo>()
            for (doc in snap.documents) {
                val gzipChunk0 = doc.getString("payloadGzipBase64")
                val resolvedJson = if (!gzipChunk0.isNullOrBlank()) {
                    val chunkCount = (doc.getLong("chunkCount") ?: 1L).toInt().coerceAtLeast(1)
                    val chunks = mutableListOf(gzipChunk0)
                    var missingChunk = false
                    if (chunkCount > 1) {
                        for (idx in 1 until chunkCount) {
                            val chunkDocId = "${doc.id}_chunk_$idx"
                            val chunkDoc = firestore.collection("cloud_backup_snapshots")
                                .document(chunkDocId)
                                .getDocumentTracked(appContext, "cloud_backup_snapshots/$chunkDocId")
                            val part = chunkDoc.getString("chunkData")
                            if (part.isNullOrBlank()) {
                                missingChunk = true
                                break
                            }
                            chunks.add(part)
                        }
                    }
                    if (missingChunk) null else runCatching {
                        com.example.util.BackupExporter.decompressGzipBase64ChunksToJson(chunks)
                    }.getOrNull()
                } else {
                    doc.getString("payloadJson")
                }

                if (resolvedJson.isNullOrBlank()) continue
                list.add(
                    CloudBackupSnapshotInfo(
                        id = doc.id,
                        storeName = doc.getString("storeName") ?: "Store Backup",
                        accountEmail = doc.getString("accountEmail") ?: "",
                        folderName = doc.getString("folderName") ?: "Kali Mata Vandar Backups",
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        sizeBytes = doc.getLong("sizeBytes") ?: resolvedJson.length.toLong(),
                        payloadJson = resolvedJson
                    )
                )
            }
            DataSyncManager.clearError()
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Document to Entity Converters
    private fun docToProduct(doc: DocumentSnapshot): Product? {
        return FirestoreDocMappers.docToProduct(doc)?.copy(needsSync = false)
    }

    private fun docToCustomer(doc: DocumentSnapshot): Customer? {
        return FirestoreDocMappers.docToCustomer(doc)?.copy(needsSync = false)
    }

    private fun docToSupplier(doc: DocumentSnapshot): Supplier? {
        val id = doc.id
        val data = doc.data ?: return null

        return Supplier(
            id = id,
            name = data["name"]?.toString() ?: "",
            phone = data["phone"]?.toString() ?: "",
            balance = (data["balance"] as? Number)?.toDouble() ?: 0.0,
            address = data["address"]?.toString() ?: "",
            gstin = data["gstin"]?.toString() ?: "",
            notes = data["notes"]?.toString() ?: "",
            photoUri = data["photoUri"]?.toString() ?: "",
            needsSync = false
        )
    }

    private fun docToSale(doc: DocumentSnapshot): Sale? {
        val id = doc.id
        val data = doc.data ?: return null

        return Sale(
            id = id,
            datetime = (data["datetime"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            totalAmount = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0,
            discount = (data["discount"] as? Number)?.toDouble() ?: 0.0,
            discountType = data["discountType"]?.toString() ?: "",
            discountValue = (data["discountValue"] as? Number)?.toDouble() ?: 0.0,
            finalAmount = (data["finalAmount"] as? Number)?.toDouble() ?: 0.0,
            paymentMode = data["paymentMode"]?.toString() ?: "CASH",
            customerId = data["customerId"]?.toString() ?: "",
            customerName = data["customerName"]?.toString() ?: "",
            isHeld = data["isHeld"] as? Boolean ?: false,
            notes = data["notes"]?.toString() ?: "",
            receivedAmount = (data["receivedAmount"] as? Number)?.toDouble() ?: 0.0,
            dueAmount = (data["dueAmount"] as? Number)?.toDouble() ?: 0.0,
            previousBalance = (data["previousBalance"] as? Number)?.toDouble() ?: 0.0,
            khataDeposit = (data["khataDeposit"] as? Number)?.toDouble() ?: 0.0,
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            dueDate = data["dueDate"]?.toString() ?: "",
            roundOffPaise = (data["roundOffPaise"] as? Number)?.toLong() ?: 0L,
            discountReason = data["discountReason"]?.toString() ?: "",
            discountApprovedBy = data["discountApprovedBy"]?.toString()
                ?: data["approvedBy"]?.toString()
                ?: "",
            utrLast4 = data["utrLast4"]?.toString() ?: "",
            deliveryChargePaise = (data["deliveryChargePaise"] as? Number)?.toLong() ?: 0L,
            deliveryChargeWaiveReason = data["deliveryChargeWaiveReason"]?.toString() ?: "",
            discountPaise = (data["discountPaise"] as? Number)?.toLong()
                ?: com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(
                    (data["discount"] as? Number)?.toDouble() ?: 0.0
                ),
            discountPercent = (data["discountPercent"] as? Number)?.toDouble() ?: 0.0,
            approvedBy = data["approvedBy"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["discountApprovedBy"]?.toString()?.takeIf { it.isNotBlank() },
            publicBillToken = data["publicBillToken"]?.toString() ?: "",
            billLinkSharedAtMs = (data["billLinkSharedAtMs"] as? Number)?.toLong() ?: 0L,
            heldByDeviceId = data["heldByDeviceId"]?.toString() ?: "",
            heldByDeviceName = data["heldByDeviceName"]?.toString() ?: "",
            createdByDeviceId = data["createdByDeviceId"]?.toString() ?: "",
            createdByDeviceName = data["createdByDeviceName"]?.toString() ?: "",
            duplicateDismissed = data["duplicateDismissed"] as? Boolean ?: false,
            isDeleted = data["isDeleted"] as? Boolean ?: false,
            deletedAt = (data["deletedAt"] as? Number)?.toLong() ?: 0L,
            needsSync = false
        )
    }

    private fun docToSaleItem(doc: DocumentSnapshot): SaleItem? {
        val data = doc.data ?: return null
        return mapToSaleItem(
            fallbackId = doc.id,
            fallbackSaleId = data["saleId"]?.toString() ?: "",
            data = data
        )
    }

    private fun extractEmbeddedSaleItems(doc: DocumentSnapshot, saleId: String): List<SaleItem> {
        val rawItems = (doc.data?.get("items") as? List<*>)
            ?: (doc.data?.get("saleItems") as? List<*>)
            ?: return emptyList()
        return rawItems.mapIndexedNotNull { idx, raw ->
            val rawMap = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val typedMap = rawMap.entries.associate { (k, v) -> k.toString() to v }
            mapToSaleItem(
                fallbackId = "${saleId}_item_$idx",
                fallbackSaleId = saleId,
                data = typedMap
            )
        }
    }

    private fun mapToSaleItem(
        fallbackId: String,
        fallbackSaleId: String,
        data: Map<String, Any?>
    ): SaleItem? {
        val saleId = (data["saleId"]?.toString()?.takeIf { it.isNotBlank() }) ?: fallbackSaleId
        if (saleId.isBlank()) return null

        val qty = (data["quantity"] as? Number)?.toDouble()
            ?: (data["qty"] as? Number)?.toDouble()
            ?: 1.0
        val unitPrice = (data["unitPrice"] as? Number)?.toDouble()
            ?: (data["price"] as? Number)?.toDouble()
            ?: 0.0
        val costPrice = (data["costPrice"] as? Number)?.toDouble() ?: 0.0
        val rawSubtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0
        val rawTotalCost = (data["totalCost"] as? Number)?.toDouble() ?: 0.0

        return SaleItem(
            id = (data["id"]?.toString()?.takeIf { it.isNotBlank() }) ?: fallbackId,
            saleId = saleId,
            productId = data["productId"]?.toString() ?: "",
            productNameEn = data["productNameEn"]?.toString()
                ?: data["nameEn"]?.toString()
                ?: data["name"]?.toString()
                ?: "",
            productNameBn = data["productNameBn"]?.toString()
                ?: data["nameBn"]?.toString()
                ?: "",
            unitType = data["unitType"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["unit"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "piece",
            quantity = qty,
            unitPrice = unitPrice,
            costPrice = costPrice,
            subtotal = if (rawSubtotal > 0.0) rawSubtotal else unitPrice * qty,
            totalCost = if (rawTotalCost > 0.0) rawTotalCost else costPrice * qty,
            mrp = (data["mrp"] as? Number)?.toDouble() ?: 0.0,
            variantBarcode = data["variantBarcode"]?.toString() ?: "",
            billDiscountShare = (data["billDiscountShare"] as? Number)?.toDouble() ?: 0.0
        )
    }

    private fun docToExpense(doc: DocumentSnapshot): Expense? {
        val id = doc.id
        val data = doc.data ?: return null

        val photo = data["billPhotoUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["receiptUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["photoUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["imageUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: ""

        return Expense(
            id = id,
            date = data["date"]?.toString() ?: "",
            category = data["category"]?.toString() ?: "",
            amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
            note = data["note"]?.toString() ?: "",
            isRecurring = data["isRecurring"] as? Boolean ?: false,
            billPhotoUri = photo,
            stockMovementId = data["stockMovementId"]?.toString() ?: "",
            subReason = data["subReason"]?.toString() ?: "",
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = (data["quantity"] as? Number)?.toDouble()
                ?: (data["qty"] as? Number)?.toDouble()
                ?: 0.0,
            unitType = data["unitType"]?.toString() ?: "",
            stockOutNotes = data["stockOutNotes"]?.toString() ?: "",
            paymentMode = data["paymentMode"]?.toString()?.trim()?.ifBlank { "CASH" } ?: "CASH",
            needsSync = false
        )
    }

    private fun docToStockOut(doc: DocumentSnapshot): StockOutEntry? {
        val id = doc.id
        val data = doc.data ?: return null
        val qty = (data["quantity"] as? Number)?.toDouble()
            ?: (data["qty"] as? Number)?.toDouble()
            ?: 0.0
        val costPrice = (data["costPrice"] as? Number)?.toDouble() ?: 0.0
        val costValue = (data["costValue"] as? Number)?.toDouble() ?: (costPrice * qty)
        val dt = (data["datetime"] as? Number)?.toLong()
            ?: (data["timestamp"] as? Number)?.toLong()
            ?: System.currentTimeMillis()
        return StockOutEntry(
            id = id,
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = qty,
            unitType = data["unitType"]?.toString() ?: "",
            reason = data["reason"]?.toString() ?: "Damaged",
            datetime = dt,
            note = data["note"]?.toString() ?: data["notes"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            costPrice = costPrice,
            costValue = costValue,
            countAsExpense = data["countAsExpense"] as? Boolean ?: true,
            linkedExpenseId = data["linkedExpenseId"]?.toString() ?: "",
            needsSync = false
        )
    }

    private fun docToLedgerEntry(doc: DocumentSnapshot): LedgerEntry? {
        return FirestoreDocMappers.docToLedgerEntry(doc)?.copy(needsSync = false)
    }

    // Entity to Map converters
    private fun productToMap(product: Product): Map<String, Any?> = mapOf(
        "id" to product.id,
        "nameEn" to product.nameEn,
        "nameBn" to product.nameBn,
        "category" to product.category,
        "unitType" to product.unitType,
        "costPrice" to product.costPrice,
        "sellingPrice" to product.sellingPrice,
        "currentStock" to product.currentStock, // Stock is decimal!
        "lowStockThreshold" to product.lowStockThreshold,
        "barcode" to product.barcode,
        "secondaryUnitType" to product.secondaryUnitType,
        "secondaryUnitRatio" to product.secondaryUnitRatio,
        "imageUri" to product.imageUri,
        "expiryDate" to product.expiryDate,
        "wholesalePrice" to product.wholesalePrice,
        "wholesaleMinQty" to product.wholesaleMinQty,
        "piecesPerBox" to product.piecesPerBox,
        "boxPrice" to product.boxPrice,
        "boxMrp" to product.boxMrp,
        "mrp" to product.mrp,
        "barcodeVariantsJson" to product.barcodeVariantsJson,
        "isOnlineVisible" to product.isOnlineVisible,
        "onlineMinOrderQty" to product.onlineMinOrderQty,
        "onlineMaxOrderQty" to product.onlineMaxOrderQty,
        "bulkUnitType" to product.bulkUnitType,
        "bulkQuantity" to product.bulkQuantity,
        "bulkPrice" to product.bulkPrice,
        "lowStockDismissed" to product.lowStockDismissed,
        "isDeleted" to product.isDeleted,
        "deletedAt" to product.deletedAt,
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs(),
        "serverUpdatedAt" to FieldValue.serverTimestamp()
    )

    private fun customerToMap(customer: Customer): Map<String, Any?> = mapOf(
        "id" to customer.id,
        "name" to customer.name,
        "phone" to customer.phone,
        "balance" to customer.balance,
        "photoUri" to customer.photoUri,
        "creditLimit" to customer.creditLimit,
        "shareToken" to customer.shareToken,
        "interestExempt" to customer.interestExempt,
        "customInterestRate" to customer.customInterestRate,
        "customGracePeriodDays" to customer.customGracePeriodDays,
        "loyaltyPoints" to customer.loyaltyPoints,
        "lifetimeLoyaltyPoints" to customer.lifetimeLoyaltyPoints,
        "lastPurchaseAt" to customer.lastPurchaseAt,
        "isDeleted" to customer.isDeleted,
        "deletedAt" to customer.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun saleToMap(sale: Sale, items: List<SaleItem> = emptyList()): Map<String, Any?> {
        val base = linkedMapOf<String, Any?>(
            "id" to sale.id,
            "datetime" to sale.datetime,
            "totalAmount" to sale.totalAmount,
            "discount" to sale.discount,
            "discountType" to sale.discountType,
            "discountValue" to sale.discountValue,
            "finalAmount" to sale.finalAmount,
            "paymentMode" to sale.paymentMode,
            "customerId" to sale.customerId,
            "customerName" to sale.customerName,
            "isHeld" to sale.isHeld,
            "notes" to sale.notes,
            "receivedAmount" to sale.receivedAmount,
            "dueAmount" to sale.dueAmount,
            "previousBalance" to sale.previousBalance,
            "khataDeposit" to sale.khataDeposit,
            "staffId" to sale.staffId,
            "staffName" to sale.staffName,
            "dueDate" to sale.dueDate,
            "roundOffPaise" to sale.roundOffPaise,
            "discountReason" to sale.discountReason,
            "discountApprovedBy" to sale.discountApprovedBy,
            "utrLast4" to sale.utrLast4,
            "deliveryChargePaise" to sale.deliveryChargePaise,
            "deliveryChargeWaiveReason" to sale.deliveryChargeWaiveReason,
            "discountPaise" to sale.discountPaise,
            "discountPercent" to sale.discountPercent,
            "approvedBy" to (sale.approvedBy ?: sale.discountApprovedBy.takeIf { it.isNotBlank() }),
            "publicBillToken" to sale.publicBillToken,
            "billLinkSharedAtMs" to sale.billLinkSharedAtMs,
            "createdByDeviceId" to sale.createdByDeviceId.take(160),
            "createdByDeviceName" to sale.createdByDeviceName.take(200),
            "duplicateDismissed" to sale.duplicateDismissed,
            "loyaltyPointsEarned" to sale.loyaltyPointsEarned,
            "loyaltyPointsRedeemed" to sale.loyaltyPointsRedeemed,
            "loyaltyDiscountAmount" to sale.loyaltyDiscountAmount,
            "appliedCouponCode" to sale.appliedCouponCode.take(64),
            "couponDiscountAmount" to sale.couponDiscountAmount,
            "isDeleted" to sale.isDeleted,
            "deletedAt" to sale.deletedAt,
            "updatedAt" to System.currentTimeMillis()
        )
        if (items.isNotEmpty() && !sale.isDeleted) {
            base["items"] = items.map { saleItemToMap(it) }
        }
        return base
    }

    private fun heldBillToMap(sale: Sale, items: List<SaleItem>): Map<String, Any?> {
        return linkedMapOf<String, Any?>(
            "id" to sale.id.take(160),
            "datetime" to sale.datetime,
            "updatedAt" to System.currentTimeMillis(),
            "totalAmount" to sale.totalAmount,
            "discount" to sale.discount,
            "discountType" to sale.discountType.take(32),
            "discountValue" to sale.discountValue,
            "discountPaise" to sale.discountPaise,
            "discountPercent" to sale.discountPercent,
            "finalAmount" to sale.finalAmount,
            "roundOffPaise" to sale.roundOffPaise,
            "paymentMode" to "HOLD",
            "isHeld" to true,
            "customerId" to sale.customerId.take(160),
            "customerName" to sale.customerName.take(200),
            "previousBalance" to sale.previousBalance,
            "notes" to sale.notes.take(2000),
            "staffId" to sale.staffId.take(200),
            "staffName" to sale.staffName.take(200),
            "heldByDeviceId" to sale.heldByDeviceId.take(160),
            "heldByDeviceName" to sale.heldByDeviceName.take(200),
            "items" to items.take(200).map { saleItemToMap(it) }
        )
    }

    private fun saleItemToMap(item: SaleItem): Map<String, Any?> = mapOf(
        "id" to item.id,
        "saleId" to item.saleId,
        "productId" to item.productId,
        "productNameEn" to item.productNameEn,
        "productNameBn" to item.productNameBn,
        "unitType" to item.unitType,
        "quantity" to item.quantity,
        "unitPrice" to item.unitPrice,
        "costPrice" to item.costPrice,
        "subtotal" to item.subtotal,
        "totalCost" to item.totalCost,
        "mrp" to item.mrp,
        "variantBarcode" to item.variantBarcode,
        "billDiscountShare" to item.billDiscountShare
    )

    private fun saleReturnToMap(saleReturn: SaleReturn, items: List<ReturnItem> = emptyList()): Map<String, Any?> {
        val resolvedReturnedAmount = if (saleReturn.returnedAmount > 0.0 || items.isEmpty()) {
            saleReturn.returnedAmount
        } else {
            items.filterNot { it.action.equals("replace", ignoreCase = true) }.sumOf { it.subtotal }
        }
        val resolvedExchangeAmount = if (saleReturn.exchangeAmount > 0.0 || items.isEmpty()) {
            saleReturn.exchangeAmount
        } else {
            items.filter { it.action.equals("replace", ignoreCase = true) }.sumOf { it.subtotal }
        }
        val base = linkedMapOf<String, Any?>(
            "id" to saleReturn.id,
            "saleId" to saleReturn.saleId,
            "voucherNumber" to saleReturn.voucherNumber.ifBlank { saleReturn.id },
            "datetime" to saleReturn.datetime,
            "customerId" to saleReturn.customerId,
            "customerName" to saleReturn.customerName,
            "totalRefundAmount" to saleReturn.totalRefundAmount,
            "returnedAmount" to resolvedReturnedAmount,
            "exchangeAmount" to resolvedExchangeAmount,
            "paymentMode" to saleReturn.paymentMode,
            "type" to saleReturn.type,
            "note" to saleReturn.note,
            "staffId" to saleReturn.staffId,
            "staffName" to saleReturn.staffName,
            "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
        )
        if (items.isNotEmpty()) {
            base["items"] = items.map { returnItemToMap(it, saleReturn.id) }
        }
        return base
    }

    private fun returnItemToMap(item: ReturnItem, fallbackReturnId: String = ""): Map<String, Any?> = mapOf(
        "id" to item.id,
        "returnId" to item.returnId.ifBlank { fallbackReturnId },
        "productId" to item.productId,
        "productNameEn" to item.productNameEn,
        "productNameBn" to item.productNameBn,
        "unitType" to item.unitType,
        "quantity" to item.quantity,
        "unitPrice" to item.unitPrice,
        "subtotal" to item.subtotal,
        "action" to item.action
    )

    private fun expenseToMap(expense: Expense): Map<String, Any?> = mapOf(
        "id" to expense.id,
        "date" to expense.date,
        "category" to expense.category,
        "amount" to expense.amount,
        "note" to expense.note,
        "isRecurring" to expense.isRecurring,
        "billPhotoUri" to expense.billPhotoUri,
        "stockMovementId" to expense.stockMovementId,
        "subReason" to expense.subReason,
        "productId" to expense.productId,
        "productName" to expense.productName,
        "quantity" to expense.quantity,
        "unitType" to expense.unitType,
        "stockOutNotes" to expense.stockOutNotes,
        "paymentMode" to expense.paymentMode.ifBlank { "CASH" },
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
    )

    private fun stockOutToMap(entry: StockOutEntry): Map<String, Any?> = mapOf(
        "id" to entry.id,
        "productId" to entry.productId,
        "productName" to entry.productName,
        "quantity" to entry.quantity,
        "qty" to entry.quantity,
        "unitType" to entry.unitType,
        "reason" to entry.reason,
        "datetime" to entry.datetime,
        "timestamp" to entry.datetime,
        "note" to entry.note,
        "notes" to entry.note,
        "staffId" to entry.staffId,
        "staffName" to entry.staffName,
        "costPrice" to entry.costPrice,
        "costValue" to entry.costValue,
        "countAsExpense" to entry.countAsExpense,
        "linkedExpenseId" to entry.linkedExpenseId,
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
    )

    private fun ledgerEntryToMap(entry: LedgerEntry): Map<String, Any?> = mapOf(
        "id" to entry.id,
        "partyType" to entry.partyType,
        "partyId" to entry.partyId,
        "partyName" to entry.partyName,
        "type" to entry.type,
        "amount" to entry.amount,
        "datetime" to entry.datetime,
        "note" to entry.note,
        "referenceId" to entry.referenceId,
        "dueDate" to entry.dueDate,
        "isDeleted" to entry.isDeleted,
        "deletedAt" to entry.deletedAt,
        "cashSource" to entry.cashSource,
        "proofPhotoUri" to entry.proofPhotoUri,
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
    )

    private fun docToBatch(doc: DocumentSnapshot): ProductBatch? {
        val id = doc.id
        val data = doc.data ?: return null

        return ProductBatch(
            id = id,
            productId = data["productId"]?.toString() ?: "",
            batchNumber = data["batchNumber"]?.toString() ?: "",
            expiryDate = data["expiryDate"]?.toString() ?: "",
            costPrice = (data["costPrice"] as? Number)?.toDouble() ?: 0.0,
            sellingPrice = (data["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
            quantity = (data["quantity"] as? Number)?.toDouble() ?: 0.0,
            mfgDate = data["mfgDate"]?.toString() ?: "",
            needsSync = false
        )
    }

    private fun batchToMap(batch: ProductBatch): Map<String, Any?> = mapOf(
        "id" to batch.id,
        "productId" to batch.productId,
        "batchNumber" to batch.batchNumber,
        "expiryDate" to batch.expiryDate,
        "costPrice" to batch.costPrice,
        "sellingPrice" to batch.sellingPrice,
        "quantity" to batch.quantity,
        "mfgDate" to batch.mfgDate,
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
    )

    private fun docToPaymentClaim(doc: DocumentSnapshot): PaymentClaim? {
        val id = doc.id
        val data = doc.data ?: return null
        val parentDoc = doc.reference.parent.parent
        val parentCollectionId = parentDoc?.parent?.id
        val resolvedCustomerId = com.example.util.KhataLinkHelper.resolveClaimCustomerId(
            fieldCustomerId = data["customerId"]?.toString(),
            parentDocId = parentDoc?.id,
            parentCollectionId = parentCollectionId
        )

        val timestamp = extractTimestampMillis(data["timestamp"])
            ?: extractTimestampMillis(data["createdAt"])
            ?: System.currentTimeMillis()

        return PaymentClaim(
            id = id,
            customerId = resolvedCustomerId,
            customerName = data["customerName"]?.toString() ?: "",
            customerPhone = data["customerPhone"]?.toString() ?: "",
            shareToken = data["shareToken"]?.toString() ?: "",
            claimedAmount = com.example.util.KhataLinkHelper.extractClaimAmount(data),
            dueBalanceAtClaim = (data["dueBalanceAtClaim"] as? Number)?.toDouble() ?: 0.0,
            timestamp = timestamp,
            status = data["status"]?.toString()?.trim()?.ifBlank { "pending" } ?: "pending",
            note = data["note"]?.toString() ?: "",
            rejectionReason = data["rejectionReason"]?.toString() ?: "",
            confirmedAt = extractTimestampMillis(data["confirmedAt"]) ?: 0L,
            confirmedBy = data["confirmedBy"]?.toString() ?: "",
            rejectedAt = extractTimestampMillis(data["rejectedAt"]) ?: 0L,
            rejectedBy = data["rejectedBy"]?.toString() ?: "",
            screenshotData = com.example.util.KhataLinkHelper.extractClaimScreenshot(data),
            screenshotUrl = data["screenshotUrl"]?.toString() ?: ""
        )
    }

    private fun paymentClaimToMap(claim: PaymentClaim): Map<String, Any?> = mapOf(
        "id" to claim.id,
        "customerId" to claim.customerId,
        "customerName" to claim.customerName,
        "customerPhone" to claim.customerPhone,
        "shareToken" to claim.shareToken,
        "claimedAmount" to claim.claimedAmount,
        "dueBalanceAtClaim" to claim.dueBalanceAtClaim,
        "timestamp" to claim.timestamp,
        "status" to claim.status,
        "note" to claim.note,
        "rejectionReason" to claim.rejectionReason,
        "confirmedAt" to claim.confirmedAt,
        "confirmedBy" to claim.confirmedBy,
        "rejectedAt" to claim.rejectedAt,
        "rejectedBy" to claim.rejectedBy,
        "screenshotData" to claim.screenshotData,
        "screenshotUrl" to claim.screenshotUrl
    )

    private fun docToPurchase(doc: DocumentSnapshot): Purchase? {
        val id = doc.id
        val data = doc.data ?: return null

        val rawPhotosList = (data["billPhotos"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: emptyList()
        val billPhotosJson = if (rawPhotosList.isNotEmpty()) {
            com.example.util.BillPhotoHelper.encodePhotosToJson(rawPhotosList)
        } else {
            data["billPhotosJson"]?.toString()?.trim().orEmpty()
        }

        return Purchase(
            id = id,
            datetime = (data["datetime"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            supplierId = data["supplierId"]?.toString() ?: "",
            supplierName = data["supplierName"]?.toString() ?: "",
            totalAmount = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0,
            amountPaid = (data["amountPaid"] as? Number)?.toDouble() ?: 0.0,
            paidVia = data["paidVia"]?.toString() ?: "CASH",
            dueAmount = (data["dueAmount"] as? Number)?.toDouble() ?: 0.0,
            previousBalance = (data["previousBalance"] as? Number)?.toDouble() ?: 0.0,
            paymentMode = data["paymentMode"]?.toString() ?: "CASH",
            notes = data["notes"]?.toString() ?: "",
            billPhotosJson = billPhotosJson,
            needsSync = false
        )
    }

    private fun docToPurchaseItem(doc: DocumentSnapshot): PurchaseItem? {
        val id = doc.id
        val data = doc.data ?: return null

        return PurchaseItem(
            id = id,
            purchaseId = data["purchaseId"]?.toString() ?: "",
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = (data["quantity"] as? Number)?.toDouble() ?: 0.0,
            unitCost = (data["unitCost"] as? Number)?.toDouble() ?: 0.0,
            subtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0,
            batchNumber = data["batchNumber"]?.toString() ?: "",
            expiryDate = data["expiryDate"]?.toString() ?: ""
        )
    }

    private fun supplierToMap(supplier: Supplier): Map<String, Any?> = mapOf(
        "id" to supplier.id,
        "name" to supplier.name,
        "phone" to supplier.phone,
        "balance" to supplier.balance,
        "address" to supplier.address,
        "gstin" to supplier.gstin,
        "notes" to supplier.notes,
        "photoUri" to supplier.photoUri,
        "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
    )

    private fun purchaseToMap(
        purchase: Purchase,
        items: List<PurchaseItem> = emptyList()
    ): Map<String, Any?> = com.example.data.sync.PurchaseSyncMergeHelper.purchaseToFirestoreMap(
        purchase = purchase,
        items = items
    )

    private fun purchaseItemToMap(
        item: PurchaseItem,
        fallbackPurchaseId: String = ""
    ): Map<String, Any?> = com.example.data.sync.PurchaseSyncMergeHelper.purchaseItemToFirestoreMap(
        item = item,
        fallbackPurchaseId = fallbackPurchaseId
    )

    private fun parseOnlineOrderItemsList(rawList: Any?): List<OnlineOrderItem> {
        val rawItems = (rawList as? List<*>) ?: emptyList<Any?>()
        return rawItems.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val qty = (map["quantity"] as? Number)?.toDouble()
                ?: (map["qty"] as? Number)?.toDouble()
                ?: 1.0
            val price = (map["unitPrice"] as? Number)?.toDouble()
                ?: (map["price"] as? Number)?.toDouble()
                ?: (map["rate"] as? Number)?.toDouble()
                ?: 0.0
            val sub = (map["subtotal"] as? Number)?.toDouble()
                ?: (map["total"] as? Number)?.toDouble()
                ?: (map["amount"] as? Number)?.toDouble()
                ?: (qty * price)
            val enName = map["nameEn"]?.toString()?.takeIf { it.isNotBlank() }
                ?: map["productNameEn"]?.toString()?.takeIf { it.isNotBlank() }
                ?: map["productName"]?.toString()?.takeIf { it.isNotBlank() }
                ?: map["name"]?.toString()?.takeIf { it.isNotBlank() }
                ?: map["title"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "Item"
            val bnName = map["nameBn"]?.toString()?.takeIf { it.isNotBlank() }
                ?: map["productNameBn"]?.toString()?.takeIf { it.isNotBlank() }
                ?: ""
            OnlineOrderItem(
                productId = map["productId"]?.toString() ?: map["id"]?.toString() ?: "",
                nameEn = enName,
                nameBn = bnName,
                quantity = qty,
                unitType = map["unitType"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: map["unit"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: "piece",
                unitPrice = price,
                subtotal = sub
            )
        }
    }

    private fun docToOnlineOrder(doc: DocumentSnapshot): OnlineOrder? {
        val id = doc.id
        val data = doc.data ?: return null

        val parsedItems = parseOnlineOrderItemsList(data["items"])
        val parsedOriginalItems = parseOnlineOrderItemsList(data["originalItems"])

        val orderNum = data["orderNumber"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["orderNo"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["orderId"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["refCode"]?.toString()?.takeIf { it.isNotBlank() }
            ?: id

        val createdMillis = extractTimestampMillis(data["createdAt"])
            ?: extractTimestampMillis(data["timestamp"])
            ?: extractTimestampMillis(data["orderedAt"])
            ?: extractTimestampMillis(data["datetime"])
            ?: extractTimestampMillis(data["date"])
            ?: 0L

        val updatedMillis = extractTimestampMillis(data["updatedAt"]) ?: createdMillis

        val total = (data["totalAmount"] as? Number)?.toDouble()
            ?: (data["finalAmount"] as? Number)?.toDouble()
            ?: (data["grandTotal"] as? Number)?.toDouble()
            ?: (data["total"] as? Number)?.toDouble()
            ?: parsedItems.sumOf { it.subtotal }

        val paidFlag = data["isPaid"] as? Boolean
        val rawPayStatus = data["paymentStatus"]?.toString()?.takeIf { it.isNotBlank() }
            ?: if (paidFlag == true) "PAID" else "PENDING"

        val geo = data["location"] as? GeoPoint ?: data["coordinates"] as? GeoPoint
        val locMap = data["location"] as? Map<*, *> ?: data["deliveryLocation"] as? Map<*, *>
        val lat = geo?.latitude
            ?: (data["latitude"] as? Number)?.toDouble()
            ?: (data["lat"] as? Number)?.toDouble()
            ?: (locMap?.get("lat") as? Number)?.toDouble()
            ?: (locMap?.get("latitude") as? Number)?.toDouble()
        val lng = geo?.longitude
            ?: (data["longitude"] as? Number)?.toDouble()
            ?: (data["lng"] as? Number)?.toDouble()
            ?: (locMap?.get("lng") as? Number)?.toDouble()
            ?: (locMap?.get("longitude") as? Number)?.toDouble()

        return OnlineOrder(
            id = id,
            orderNumber = orderNum,
            customerId = data["customerId"]?.toString()
                ?: data["userId"]?.toString()
                ?: data["uid"]?.toString()
                ?: "",
            customerName = data["customerName"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["name"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["userName"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "Customer",
            customerPhone = data["customerPhone"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["phone"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["mobile"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "",
            orderType = data["orderType"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["fulfillmentType"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["deliveryType"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["type"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "PICKUP",
            deliveryAddress = data["deliveryAddress"]?.toString()
                ?: data["address"]?.toString()
                ?: "",
            deliveryTimeSlot = data["deliveryTimeSlot"]?.toString()
                ?: data["timeSlot"]?.toString()
                ?: data["slot"]?.toString()
                ?: "",
            status = data["status"]?.toString()?.takeIf { it.isNotBlank() } ?: "PENDING",
            paymentStatus = rawPayStatus,
            paymentMode = data["paymentMode"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["paymentMethod"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "COD",
            paymentPreference = data["paymentPreference"]?.toString()?.trim().orEmpty(),
            items = parsedItems,
            totalAmount = total,
            discountType = data["discountType"]?.toString()?.trim().orEmpty(),
            discountValue = (data["discountValue"] as? Number)?.toDouble() ?: 0.0,
            discountAmount = (data["discountAmount"] as? Number)?.toDouble() ?: 0.0,
            deliveryChargePaise = (data["deliveryChargePaise"] as? Number)?.toLong() ?: 0L,
            deliveryChargeWaiveReason = data["deliveryChargeWaiveReason"]?.toString() ?: "",
            roundOffPaise = (data["roundOffPaise"] as? Number)?.toLong() ?: 0L,
            finalTotal = (data["finalTotal"] as? Number)?.toDouble() ?: 0.0,
            itemsSubtotalPaise = (data["itemsSubtotalPaise"] as? Number)?.toLong() ?: 0L,
            freeDeliveryApplied = data["freeDeliveryApplied"] as? Boolean ?: false,
            freeDeliveryThresholdPaise = (data["freeDeliveryThresholdPaise"] as? Number)?.toLong() ?: 0L,
            chargeSource = data["chargeSource"]?.toString()?.trim().orEmpty(),
            totalPaise = (data["totalPaise"] as? Number)?.toLong() ?: 0L,
            chargeLockedAt = (data["chargeLockedAt"] as? Number)?.toLong() ?: 0L,
            createdAt = createdMillis,
            updatedAt = updatedMillis,
            note = data["note"]?.toString()
                ?: data["notes"]?.toString()
                ?: data["instructions"]?.toString()
                ?: "",
            cancellationReason = data["cancellationReason"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["rejectionReason"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["cancelReason"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "",
            latitude = lat,
            longitude = lng,
            publicBillToken = data["publicBillToken"]?.toString() ?: "",
            billLinkSharedAtMs = (data["billLinkSharedAtMs"] as? Number)?.toLong() ?: 0L,
            editedByStore = data["editedByStore"] as? Boolean ?: false,
            editedAt = extractTimestampMillis(data["editedAt"]) ?: 0L,
            editedNote = data["editedNote"]?.toString()?.trim().orEmpty(),
            originalItems = parsedOriginalItems,
            originalTotalAmount = (data["originalTotalAmount"] as? Number)?.toDouble() ?: 0.0,
            originalTotalPaise = (data["originalTotalPaise"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun extractTimestampMillis(raw: Any?): Long? {
        return when (raw) {
            is Number -> raw.toLong()
            is Timestamp -> raw.toDate().time
            is Date -> raw.time
            is String -> {
                val trimmed = raw.trim()
                trimmed.toLongOrNull() ?: try {
                    val patterns = listOf(
                        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                        "yyyy-MM-dd'T'HH:mm:ss'Z'",
                        "yyyy-MM-dd HH:mm:ss",
                        "yyyy-MM-dd HH:mm",
                        "yyyy-MM-dd"
                    )
                    var parsed: Long? = null
                    for (p in patterns) {
                        try {
                            parsed = SimpleDateFormat(p, Locale.US).parse(trimmed)?.time
                            if (parsed != null) break
                        } catch (_: Exception) {
                        }
                    }
                    parsed
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
    }

    // ==================== Staff, Attendance & Payroll Cloud Sync ====================

    private fun docToEmployee(doc: DocumentSnapshot): Employee? {
        val data = doc.data ?: return null
        return Employee(
            id = doc.id,
            name = data["name"]?.toString() ?: "",
            email = data["email"]?.toString() ?: "",
            phone = data["phone"]?.toString() ?: "",
            pin = data["pin"]?.toString() ?: "",
            role = data["role"]?.toString()?.ifBlank { "EMPLOYEE" } ?: "EMPLOYEE",
            designation = data["designation"]?.toString() ?: "",
            salaryType = data["salaryType"]?.toString()?.ifBlank { "MONTHLY" } ?: "MONTHLY",
            baseSalary = (data["baseSalary"] as? Number)?.toDouble() ?: 0.0,
            joiningDate = data["joiningDate"]?.toString() ?: "",
            address = data["address"]?.toString() ?: "",
            emergencyContact = data["emergencyContact"]?.toString() ?: "",
            notes = data["notes"]?.toString() ?: "",
            canMakeSales = data["canMakeSales"] as? Boolean ?: true,
            canViewCostPrice = data["canViewCostPrice"] as? Boolean ?: false,
            canManageInventory = data["canManageInventory"] as? Boolean ?: false,
            canViewKhata = data["canViewKhata"] as? Boolean ?: false,
            canManageExpenses = data["canManageExpenses"] as? Boolean ?: false,
            canViewReports = data["canViewReports"] as? Boolean ?: false,
            canAccessSettings = data["canAccessSettings"] as? Boolean ?: false,
            canGiveDiscount = data["canGiveDiscount"] as? Boolean ?: false,
            canDeleteSales = data["canDeleteSales"] as? Boolean ?: false,
            isActive = data["isActive"] as? Boolean ?: true,
            createdAt = extractTimestampMillis(data["createdAt"]) ?: System.currentTimeMillis(),
            needsSync = false
        )
    }

    private fun docToAttendance(doc: DocumentSnapshot): EmployeeAttendance? {
        val data = doc.data ?: return null
        return EmployeeAttendance(
            id = doc.id,
            employeeId = data["employeeId"]?.toString() ?: "",
            employeeName = data["employeeName"]?.toString() ?: "",
            date = data["date"]?.toString() ?: "",
            status = data["status"]?.toString() ?: "Present",
            checkInTime = data["checkInTime"]?.toString() ?: "",
            checkOutTime = data["checkOutTime"]?.toString() ?: "",
            note = data["note"]?.toString() ?: "",
            needsSync = false
        )
    }

    private fun docToSalaryDue(doc: DocumentSnapshot): EmployeeSalaryDue? {
        val data = doc.data ?: return null
        return EmployeeSalaryDue(
            id = doc.id,
            employeeId = data["employeeId"]?.toString() ?: "",
            employeeName = data["employeeName"]?.toString() ?: "",
            monthYear = data["monthYear"]?.toString() ?: "",
            amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
            calculatedDate = extractTimestampMillis(data["calculatedDate"]) ?: System.currentTimeMillis(),
            status = data["status"]?.toString() ?: "PENDING",
            needsSync = false
        )
    }

    private fun docToSalaryPayment(doc: DocumentSnapshot): EmployeeSalaryPayment? {
        val data = doc.data ?: return null
        return EmployeeSalaryPayment(
            id = doc.id,
            employeeId = data["employeeId"]?.toString() ?: "",
            employeeName = data["employeeName"]?.toString() ?: "",
            amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
            paymentDate = extractTimestampMillis(data["paymentDate"]) ?: System.currentTimeMillis(),
            paymentMode = data["paymentMode"]?.toString() ?: "CASH",
            note = data["note"]?.toString() ?: "",
            needsSync = false
        )
    }

    private fun docToEmployeeAdvance(doc: DocumentSnapshot): EmployeeAdvance? {
        val data = doc.data ?: return null
        return EmployeeAdvance(
            id = doc.id,
            employeeId = data["employeeId"]?.toString() ?: "",
            employeeName = data["employeeName"]?.toString() ?: "",
            amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
            date = extractTimestampMillis(data["date"]) ?: System.currentTimeMillis(),
            note = data["note"]?.toString() ?: "",
            status = data["status"]?.toString() ?: "PENDING",
            needsSync = false
        )
    }

    fun streamEmployees(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<Employee>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "employees", restartReason)
        val registration = firestore.collection("employees")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Employees snapshot error: ${error.message}")
                    if (handleListenerError("Employees", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("employees", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToEmployee(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushEmployee(employee: Employee): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            val payload = mapOf(
                "name" to employee.name,
                "email" to employee.email,
                "phone" to employee.phone,
                "pin" to employee.pin,
                "role" to employee.role,
                "designation" to employee.designation,
                "salaryType" to employee.salaryType,
                "baseSalary" to employee.baseSalary,
                "joiningDate" to employee.joiningDate,
                "address" to employee.address,
                "emergencyContact" to employee.emergencyContact,
                "notes" to employee.notes,
                "canMakeSales" to employee.canMakeSales,
                "canViewCostPrice" to employee.canViewCostPrice,
                "canManageInventory" to employee.canManageInventory,
                "canViewKhata" to employee.canViewKhata,
                "canManageExpenses" to employee.canManageExpenses,
                "canViewReports" to employee.canViewReports,
                "canAccessSettings" to employee.canAccessSettings,
                "canGiveDiscount" to employee.canGiveDiscount,
                "canDeleteSales" to employee.canDeleteSales,
                "isActive" to employee.isActive,
                "createdAt" to employee.createdAt,
                "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            )
            firestore.collection("employees").document(employee.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushEmployee failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun deleteEmployee(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            firestore.collection("employees").document(id).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "deleteEmployee failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamAttendance(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<EmployeeAttendance>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "employee_attendance", restartReason)
        val registration = firestore.collection("employee_attendance")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Attendance snapshot error: ${error.message}")
                    if (handleListenerError("Attendance", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("employee_attendance", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToAttendance(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushAttendance(entry: EmployeeAttendance): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            val payload = mapOf(
                "employeeId" to entry.employeeId,
                "employeeName" to entry.employeeName,
                "date" to entry.date,
                "status" to entry.status,
                "checkInTime" to entry.checkInTime,
                "checkOutTime" to entry.checkOutTime,
                "note" to entry.note,
                "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            )
            firestore.collection("employee_attendance").document(entry.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushAttendance failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamSalaryDues(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<EmployeeSalaryDue>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "employee_salary_dues", restartReason)
        val registration = firestore.collection("employee_salary_dues")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryDues snapshot error: ${error.message}")
                    if (handleListenerError("SalaryDues", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("employee_salary_dues", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToSalaryDue(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushSalaryDue(due: EmployeeSalaryDue): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            val payload = mapOf(
                "employeeId" to due.employeeId,
                "employeeName" to due.employeeName,
                "monthYear" to due.monthYear,
                "amount" to due.amount,
                "calculatedDate" to due.calculatedDate,
                "status" to due.status,
                "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            )
            firestore.collection("employee_salary_dues").document(due.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushSalaryDue failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamSalaryPayments(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<EmployeeSalaryPayment>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "employee_salary_payments", restartReason)
        val registration = firestore.collection("employee_salary_payments")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryPayments snapshot error: ${error.message}")
                    if (handleListenerError("SalaryPayments", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("employee_salary_payments", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToSalaryPayment(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushSalaryPayment(payment: EmployeeSalaryPayment): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            val payload = mapOf(
                "employeeId" to payment.employeeId,
                "employeeName" to payment.employeeName,
                "amount" to payment.amount,
                "paymentDate" to payment.paymentDate,
                "paymentMode" to payment.paymentMode,
                "note" to payment.note,
                "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            )
            firestore.collection("employee_salary_payments").document(payment.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushSalaryPayment failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamEmployeeAdvances(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<EmployeeAdvance>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "employee_advances", restartReason)
        val registration = firestore.collection("employee_advances")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "EmployeeAdvances snapshot error: ${error.message}")
                    if (handleListenerError("EmployeeAdvances", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("employee_advances", snapshot, hasServerSnapshot)
                    trySend(snapshot.documents.mapNotNull { docToEmployeeAdvance(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushEmployeeAdvance(advance: EmployeeAdvance): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Offline"))
        return try {
            val payload = mapOf(
                "employeeId" to advance.employeeId,
                "employeeName" to advance.employeeName,
                "amount" to advance.amount,
                "date" to advance.date,
                "note" to advance.note,
                "status" to advance.status,
                "updatedAt" to com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()
            )
            firestore.collection("employee_advances").document(advance.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushEmployeeAdvance failed: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== One-Shot Timestamp-Delta Sync Helpers ====================

    private suspend fun <T> fetchCollectionDeltaBatch(
        collectionName: String,
        afterUpdatedAtMs: Long?,
        mapper: (DocumentSnapshot) -> T?,
        isSoftDeleted: (T) -> Boolean = { false },
        idOf: (T) -> String = { "" }
    ): Result<IncrementalDocBatch<T>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val base = firestore.collection(collectionName)
            val query = if (afterUpdatedAtMs != null) {
                base.whereGreaterThan("updatedAt", afterUpdatedAtMs)
            } else {
                base
            }
            val snap = query.getQueryTracked(appContext, collectionName, Source.SERVER)
            val active = mutableListOf<T>()
            val deletedIds = linkedSetOf<String>()
            val observedUpdatedAtMs = ArrayList<Long>(snap.documents.size)
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val row = mapper(doc) ?: continue
                if (isSoftDeleted(row)) {
                    val cleanId = idOf(row).ifBlank { doc.id }
                    if (cleanId.isNotBlank()) deletedIds.add(cleanId)
                } else {
                    active.add(row)
                }
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchExpensesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<Expense>> =
        fetchCollectionDeltaBatch("expenses", afterUpdatedAtMs, ::docToExpense)

    suspend fun fetchStockOutsDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<StockOutEntry>> =
        fetchCollectionDeltaBatch("stock_out_entries", afterUpdatedAtMs, ::docToStockOut)

    suspend fun fetchEmployeesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<Employee>> =
        fetchCollectionDeltaBatch("employees", afterUpdatedAtMs, ::docToEmployee)

    suspend fun fetchAttendanceDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<EmployeeAttendance>> =
        fetchCollectionDeltaBatch("employee_attendance", afterUpdatedAtMs, ::docToAttendance)

    suspend fun fetchSalaryDuesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<EmployeeSalaryDue>> =
        fetchCollectionDeltaBatch("employee_salary_dues", afterUpdatedAtMs, ::docToSalaryDue)

    suspend fun fetchSalaryPaymentsDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<EmployeeSalaryPayment>> =
        fetchCollectionDeltaBatch("employee_salary_payments", afterUpdatedAtMs, ::docToSalaryPayment)

    suspend fun fetchEmployeeAdvancesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<EmployeeAdvance>> =
        fetchCollectionDeltaBatch("employee_advances", afterUpdatedAtMs, ::docToEmployeeAdvance)

    suspend fun fetchRewardCouponsDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<RewardCoupon>> =
        fetchCollectionDeltaBatch(
            collectionName = "reward_coupons",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToRewardCoupon,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchLoyaltyTransactionsDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<LoyaltyTransaction>> =
        fetchCollectionDeltaBatch(
            collectionName = "loyalty_transactions",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToLoyaltyTransaction,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchStockTransfersDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<StockTransfer>> =
        fetchCollectionDeltaBatch(
            collectionName = "stock_transfers",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToStockTransfer,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchShop2PaymentsDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<Shop2Payment>> =
        fetchCollectionDeltaBatch(
            collectionName = "shop2_payments",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToShop2Payment,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchShop2ShortagesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<Shop2ShortageItem>> =
        fetchCollectionDeltaBatch(
            collectionName = "shop2_shortages",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToShop2ShortageItem,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchShop2ChargesDelta(afterUpdatedAtMs: Long?): Result<IncrementalDocBatch<Shop2Charge>> =
        fetchCollectionDeltaBatch(
            collectionName = "shop2_charges",
            afterUpdatedAtMs = afterUpdatedAtMs,
            mapper = FirestoreDocMappers::docToShop2Charge,
            isSoftDeleted = { it.isDeleted },
            idOf = { it.id }
        )

    suspend fun fetchPurchasesWithItemsDelta(afterUpdatedAtMs: Long?): Result<IncrementalPurchasesBatch> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val base = firestore.collection("purchases")
            val query = if (afterUpdatedAtMs != null) {
                base.whereGreaterThan("updatedAt", afterUpdatedAtMs)
            } else {
                base
            }
            val snap = query.getQueryTracked(appContext, "purchases", Source.SERVER)
            val purchasesList = mutableListOf<Purchase>()
            val embeddedItems = mutableListOf<PurchaseItem>()
            val observedUpdatedAtMs = ArrayList<Long>(snap.documents.size)
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val purchase = docToPurchase(doc) ?: continue
                purchasesList.add(purchase)
                embeddedItems.addAll(FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purchase.id))
            }
            Result.success(
                IncrementalPurchasesBatch(
                    activePurchases = purchasesList,
                    embeddedItems = embeddedItems,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchSaleReturnsWithItemsDelta(afterUpdatedAtMs: Long?): Result<IncrementalSaleReturnsBatch> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val base = firestore.collection("sales_returns")
            val query = if (afterUpdatedAtMs != null) {
                base.whereGreaterThan("updatedAt", afterUpdatedAtMs)
            } else {
                base
            }
            val snap = query.getQueryTracked(appContext, "sales_returns", Source.SERVER)
            val returnsList = mutableListOf<SaleReturn>()
            val embeddedItems = mutableListOf<ReturnItem>()
            val observedUpdatedAtMs = ArrayList<Long>(snap.documents.size)
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val ret = docToSaleReturn(doc) ?: continue
                returnsList.add(ret)
                embeddedItems.addAll(extractEmbeddedReturnItems(doc, ret.id))
            }
            Result.success(
                IncrementalSaleReturnsBatch(
                    activeReturns = returnsList,
                    embeddedItems = embeddedItems,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    /**
     * Deletes all operational store collections and customer nested subcollections from Firestore
     * in safe WriteBatch chunks (<= 400 writes per batch) using SERVER reads so offline callers
     * fail fast instead of silently skipping cloud deletion.
     *
     * Preserves: users, preassigned_roles, roles_config, employees, employee_attendance,
     * employee_salary_dues, employee_salary_payments, employee_advances, store_settings, cloud_backups.
     */
    suspend fun wipeAllBusinessData(
        localAppliedWipeEpoch: Long = 0L,
        onProgress: (stage: String, deletedDocs: Int) -> Unit = { _, _ -> }
    ): Result<WipeCloudDataResult> {
        val firestore = db ?: return Result.failure(
            IllegalStateException("Cloud unavailable. Connect to internet and sign in first.")
        )

        suspend fun deleteRefsInBatches(
            refs: List<DocumentReference>,
            stageLabel: String,
            runningTotal: Int
        ): Int {
            if (refs.isEmpty()) return 0
            var deletedHere = 0
            for (chunk in refs.chunked(WIPE_BATCH_SIZE)) {
                val batch = firestore.batch()
                for (ref in chunk) {
                    batch.delete(ref)
                }
                batch.commit().await()
                deletedHere += chunk.size
                onProgress(stageLabel, runningTotal + deletedHere)
            }
            return deletedHere
        }

        return try {
            // Re-enable Firestore network first in case SDK queued/paused after prior stream failures.
            ensureNetworkEnabled()

            var totalDeleted = 0
            var clearedCollections = 0

            val previousRemoteEpoch = try {
                val settingsDoc = firestore.collection("store_settings")
                    .document("main_store_profile")
                    .getDocumentTracked(appContext, "store_settings/main_store_profile", Source.SERVER)
                (settingsDoc.get("dataWipeEpoch") as? Number)?.toLong() ?: 0L
            } catch (_: Exception) {
                0L
            }

            // 1. Delete nested customer subcollections (public_ledger, payment_claims) before parent customers
            onProgress("customers_subcollections", totalDeleted)
            val customerDocs = firestore.collection("customers").getQueryTracked(appContext, "customers", Source.SERVER).documents
            val subRefs = mutableListOf<DocumentReference>()
            for (custDoc in customerDocs) {
                for (subName in com.example.util.StoreWipePolicy.CUSTOMER_SUBCOLLECTIONS) {
                    val subSnap = custDoc.reference.collection(subName).getQueryTracked(appContext, "customers/$subName", Source.SERVER)
                    subRefs.addAll(subSnap.documents.map { it.reference })
                }
            }
            if (subRefs.isNotEmpty()) {
                totalDeleted += deleteRefsInBatches(subRefs, "customers_subcollections", totalDeleted)
            }

            // Also sweep orphaned payment_claims via collectionGroup (already enabled in rules)
            val cgPaymentClaims = firestore.collectionGroup("payment_claims").getQueryTracked(appContext, "cg:payment_claims", Source.SERVER)
            if (!cgPaymentClaims.isEmpty) {
                val extraRefs = cgPaymentClaims.documents.map { it.reference }
                totalDeleted += deleteRefsInBatches(extraRefs, "payment_claims", totalDeleted)
            }

            // Best-effort sweep of orphaned public_ledger docs if collectionGroup read is permitted
            try {
                val cgPublicLedger = firestore.collectionGroup("public_ledger").getQueryTracked(appContext, "cg:public_ledger", Source.SERVER)
                if (!cgPublicLedger.isEmpty) {
                    val extraRefs = cgPublicLedger.documents.map { it.reference }
                    totalDeleted += deleteRefsInBatches(extraRefs, "public_ledger", totalDeleted)
                }
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    throw e
                }
                Log.w(TAG, "Skipping collectionGroup public_ledger sweep (per-customer subcollections already cleared).")
            }

            // 2. Delete all core business collections (fail cleanly if offline or unauthorized)
            for (collectionName in com.example.util.StoreWipePolicy.CORE_FIRESTORE_COLLECTIONS) {
                onProgress(collectionName, totalDeleted)
                val refs = if (collectionName == "customers") {
                    customerDocs.map { it.reference }
                } else {
                    firestore.collection(collectionName).getQueryTracked(appContext, collectionName, Source.SERVER).documents.map { it.reference }
                }
                if (refs.isNotEmpty()) {
                    totalDeleted += deleteRefsInBatches(refs, collectionName, totalDeleted)
                }
                clearedCollections++
            }

            // 3. Delete optional/legacy business collections best-effort
            for (collectionName in com.example.util.StoreWipePolicy.OPTIONAL_FIRESTORE_COLLECTIONS) {
                try {
                    onProgress(collectionName, totalDeleted)
                    val refs = firestore.collection(collectionName).getQueryTracked(appContext, collectionName, Source.SERVER)
                        .documents.map { it.reference }
                    if (refs.isNotEmpty()) {
                        totalDeleted += deleteRefsInBatches(refs, collectionName, totalDeleted)
                    }
                    clearedCollections++
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        throw e
                    }
                    Log.w(TAG, "Skipping optional collection '$collectionName' (no rule access).")
                }
            }

            // 4. Publish monotonic wipe epoch to preserved `store_settings/main_store_profile`
            // so every other signed-in device (online now or reconnecting later) clears local Room
            // and never re-uploads pre-wipe data.
            val nowMs = System.currentTimeMillis()
            val wipeEpoch = com.example.util.StoreWipePolicy.resolveMonotonicWipeEpoch(
                nowMs = nowMs,
                previousRemoteEpoch = previousRemoteEpoch,
                localAppliedEpoch = localAppliedWipeEpoch
            )
            val wipeId = java.util.UUID.randomUUID().toString()
            firestore.collection("store_settings")
                .document("main_store_profile")
                .set(
                    mapOf(
                        "dataWipeEpoch" to wipeEpoch,
                        "dataWipeId" to wipeId,
                        "dataWipedAt" to nowMs,
                        "updatedAt" to nowMs
                    ),
                    SetOptions.merge()
                )
                .await()

            DataSyncManager.recordSuccess("Wiped $totalDeleted cloud records across $clearedCollections collections")
            Result.success(
                WipeCloudDataResult(
                    totalDeletedDocs = totalDeleted,
                    collectionsCleared = clearedCollections,
                    deletedAtMs = nowMs,
                    wipeEpoch = wipeEpoch,
                    wipeId = wipeId
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "wipeAllBusinessData failed: ${e.message}", e)
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            DataSyncManager.recordError("Cloud wipe failed: ${friendly.messageEn}", e.stackTraceToString(), e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    /**
     * Uploads a merged [com.example.util.MergeExecutionPlan] to the active store's Firestore
     * in small photo-safe WriteBatches (<= 60 ops or <= 350 KB per batch) with a per-batch
     * timeout (default 25s), live doc/batch progress, and per-batch checkpoint callbacks so
     * partial progress is preserved if any batch times out or the user chooses to finish locally.
     */
    suspend fun pushMergedStoreDataInBatches(
        plan: com.example.util.MergeExecutionPlan,
        productsForPush: List<Product> = plan.productsToUpsert,
        catalogMirrorIds: Set<String> = emptySet(),
        perBatchTimeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS,
        shouldStop: () -> Boolean = { false },
        onProgress: (TransferCloudProgress) -> Unit = {},
        onBatchCheckpoint: suspend (TransferCloudBatchCheckpoint) -> Unit = {}
    ): TransferCloudUploadReport {
        val firestore = db ?: return TransferCloudUploadReport(
            succeeded = false,
            failureReason = "Cloud unavailable. Sign in and connect to internet to sync transferred data."
        )

        data class BatchWriteOp(
            val ref: DocumentReference,
            val data: Map<String, Any?>,
            val merge: Boolean = true,
            val approxBytes: Int = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES,
            val entityKind: String = "",
            val entityId: String = ""
        )

        // 1. Pre-chunk products & public_catalog mirrors
        val validProducts = productsForPush.filter { it.id.isNotBlank() }
        val productItems = validProducts.map { prod ->
            val safeImage = TransferBatchPolicy.sanitizeInlineMediaForCloud(prod.imageUri)
            val safeProd = if (safeImage == prod.imageUri) prod else prod.copy(imageUri = safeImage)
            val mirror = safeProd.id in catalogMirrorIds
            val neededOps = if (mirror) 2 else 1
            val productBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeProd.imageUri.length
            val mirrorBytes = if (mirror) {
                com.example.util.OnlineCatalogPublisher.estimateCatalogPayloadBytes(safeProd)
            } else 0
            BatchPayloadItem(
                item = safeProd,
                opCount = neededOps,
                approxBytes = productBytes + mirrorBytes
            )
        }
        val productChunks = TransferBatchPolicy.chunkItemsForTransfer(
            items = productItems,
            maxOps = TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS,
            maxBytes = TransferBatchPolicy.TRANSFER_MAX_BATCH_BYTES
        )

        // 2. Build all remaining document writes (guarding any oversized inline media fields)
        val recordOps = mutableListOf<BatchWriteOp>()

        for (b in plan.batchesToUpsert) {
            if (b.id.isNotBlank()) {
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("product_batches").document(b.id),
                        data = batchToMap(b),
                        entityKind = "batch",
                        entityId = b.id
                    )
                )
            }
        }

        for (c in plan.customersToUpsert) {
            if (c.id.isNotBlank()) {
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(c.photoUri)
                val safeCustomer = if (safePhoto == c.photoUri) c else c.copy(photoUri = safePhoto)
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("customers").document(c.id),
                        data = customerToMap(safeCustomer),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeCustomer.photoUri.length,
                        entityKind = "customer",
                        entityId = c.id
                    )
                )
                val token = c.shareToken.trim()
                if (token.isNotBlank()) {
                    recordOps.add(
                        BatchWriteOp(
                            ref = firestore.collection("shareLinks").document(token),
                            data = com.example.util.KhataLinkHelper.buildShareLinkCreateMap(
                                customerId = c.id,
                                customerName = c.name,
                                createdAtValue = FieldValue.serverTimestamp()
                            )
                        )
                    )
                }
            }
        }

        for (s in plan.suppliersToUpsert) {
            if (s.id.isNotBlank()) {
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(s.photoUri)
                val safeSupplier = if (safePhoto == s.photoUri) s else s.copy(photoUri = safePhoto)
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("suppliers").document(s.id),
                        data = supplierToMap(safeSupplier),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeSupplier.photoUri.length,
                        entityKind = "supplier",
                        entityId = s.id
                    )
                )
            }
        }

        val purchaseItemsByPurchaseId = plan.purchaseItemsToUpsert.groupBy { it.purchaseId }
        for (p in plan.purchasesToUpsert) {
            if (p.id.isNotBlank()) {
                val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(
                    raw = p.billPhotosJson,
                    maxChars = TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS
                )
                val safePurchase = if (safePhotos == p.billPhotosJson) p else p.copy(billPhotosJson = safePhotos)
                val embedded = purchaseItemsByPurchaseId[p.id].orEmpty()
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("purchases").document(p.id),
                        data = purchaseToMap(safePurchase, embedded),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES +
                            safePurchase.billPhotosJson.length +
                            embedded.size * 220,
                        entityKind = "purchase",
                        entityId = p.id
                    )
                )
            }
        }

        for (pi in plan.purchaseItemsToUpsert) {
            if (pi.id.isNotBlank()) {
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("purchase_items").document(pi.id),
                        data = purchaseItemToMap(pi)
                    )
                )
            }
        }

        val saleItemsBySaleId = plan.saleItemsToUpsert.groupBy { it.saleId }
        for (sale in plan.salesToUpsert) {
            if (sale.id.isNotBlank()) {
                val embedded = saleItemsBySaleId[sale.id].orEmpty()
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("sales").document(sale.id),
                        data = saleToMap(sale, embedded),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + embedded.size * 260,
                        entityKind = "sale",
                        entityId = sale.id
                    )
                )
            }
        }

        val returnItemsByReturnId = plan.returnItemsToUpsert.groupBy { it.returnId }
        for (ret in plan.saleReturnsToUpsert) {
            if (ret.id.isNotBlank()) {
                val embedded = returnItemsByReturnId[ret.id].orEmpty()
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("sales_returns").document(ret.id),
                        data = saleReturnToMap(ret, embedded),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + embedded.size * 220,
                        entityKind = "sale_return",
                        entityId = ret.id
                    )
                )
            }
        }

        for (ri in plan.returnItemsToUpsert) {
            if (ri.id.isNotBlank()) {
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("return_items").document(ri.id),
                        data = returnItemToMap(ri)
                    )
                )
            }
        }

        for (so in plan.stockOutToUpsert) {
            if (so.id.isNotBlank()) {
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("stock_out_entries").document(so.id),
                        data = stockOutToMap(so),
                        entityKind = "stock_out",
                        entityId = so.id
                    )
                )
            }
        }

        for (exp in plan.expensesToUpsert) {
            if (exp.id.isNotBlank()) {
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(exp.billPhotoUri)
                val safeExpense = if (safePhoto == exp.billPhotoUri) exp else exp.copy(billPhotoUri = safePhoto)
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("expenses").document(exp.id),
                        data = expenseToMap(safeExpense),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeExpense.billPhotoUri.length,
                        entityKind = "expense",
                        entityId = exp.id
                    )
                )
            }
        }

        for (entry in plan.ledgerEntriesToUpsert) {
            if (entry.id.isNotBlank()) {
                val ledgerMap = ledgerEntryToMap(entry)
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("ledger_entries").document(entry.id),
                        data = ledgerMap,
                        entityKind = "ledger",
                        entityId = entry.id
                    )
                )
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                    recordOps.add(
                        BatchWriteOp(
                            ref = firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            data = ledgerMap
                        )
                    )
                }
            }
        }

        val recordChunks = TransferBatchPolicy.chunkItemsForTransfer(
            items = recordOps.map { BatchPayloadItem(item = it, opCount = 1, approxBytes = it.approxBytes) },
            maxOps = TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS,
            maxBytes = TransferBatchPolicy.TRANSFER_MAX_BATCH_BYTES
        )

        val includeCategories = plan.categoriesChanged && plan.mergedCategories.isNotEmpty()
        val totalPlannedDocs = productItems.sumOf { it.opCount } + recordOps.size + (if (includeCategories) 1 else 0)
        val totalBatches = productChunks.size + recordChunks.size + (if (includeCategories) 1 else 0)

        if (totalPlannedDocs == 0) {
            return TransferCloudUploadReport(
                uploadedDocs = 0,
                totalPlannedDocs = 0,
                succeeded = true
            )
        }

        var committedDocs = 0
        var completedBatches = 0

        return try {
            // Phase A: Products & public_catalog mirrors
            if (productChunks.isNotEmpty()) {
                val productsCol = firestore.collection("products")
                val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                for (chunk in productChunks) {
                    if (shouldStop()) {
                        return TransferCloudUploadReport(
                            uploadedDocs = committedDocs,
                            totalPlannedDocs = totalPlannedDocs,
                            succeeded = false,
                            cancelledByUser = true,
                            failureReason = "Moved remaining records to background sync."
                        )
                    }
                    val currentBatchNum = completedBatches + 1
                    onProgress(
                        TransferCloudProgress(
                            stage = "products",
                            uploadedDocs = committedDocs,
                            totalDocs = totalPlannedDocs,
                            currentBatch = currentBatchNum,
                            totalBatches = totalBatches
                        )
                    )
                    val batch = firestore.batch()
                    val committedProductIds = mutableSetOf<String>()
                    val committedCatalogIds = mutableSetOf<String>()
                    var opsInChunk = 0
                    for (product in chunk) {
                        batch.set(productsCol.document(product.id), productToMap(product), SetOptions.merge())
                        committedProductIds.add(product.id)
                        opsInChunk++
                        if (product.id in catalogMirrorIds) {
                            batch.set(
                                catalogCol.document(product.id),
                                com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                    product = product,
                                    updatedAtValue = FieldValue.serverTimestamp()
                                )
                            )
                            committedCatalogIds.add(product.id)
                            opsInChunk++
                        }
                    }
                    withTimeout(perBatchTimeoutMs) {
                        batch.commit().await()
                    }
                    committedDocs += opsInChunk
                    completedBatches++
                    onBatchCheckpoint(
                        TransferCloudBatchCheckpoint(
                            committedDocsCount = opsInChunk,
                            productIds = committedProductIds,
                            catalogMirrorIds = committedCatalogIds
                        )
                    )
                    onProgress(
                        TransferCloudProgress(
                            stage = "products",
                            uploadedDocs = committedDocs,
                            totalDocs = totalPlannedDocs,
                            currentBatch = completedBatches,
                            totalBatches = totalBatches
                        )
                    )
                }
            }

            // Phase B: Batches, customers, khata/ledger, suppliers, purchases, sales, returns, stock-out & expenses
            if (recordChunks.isNotEmpty()) {
                for (chunk in recordChunks) {
                    if (shouldStop()) {
                        return TransferCloudUploadReport(
                            uploadedDocs = committedDocs,
                            totalPlannedDocs = totalPlannedDocs,
                            succeeded = false,
                            cancelledByUser = true,
                            failureReason = "Moved remaining records to background sync."
                        )
                    }
                    val currentBatchNum = completedBatches + 1
                    onProgress(
                        TransferCloudProgress(
                            stage = "records",
                            uploadedDocs = committedDocs,
                            totalDocs = totalPlannedDocs,
                            currentBatch = currentBatchNum,
                            totalBatches = totalBatches
                        )
                    )
                    val batch = firestore.batch()
                    val batchIds = mutableSetOf<String>()
                    val customerIds = mutableSetOf<String>()
                    val ledgerIds = mutableSetOf<String>()
                    val supplierIds = mutableSetOf<String>()
                    val purchaseIds = mutableSetOf<String>()
                    val saleIds = mutableSetOf<String>()
                    val saleReturnIds = mutableSetOf<String>()
                    val stockOutIds = mutableSetOf<String>()
                    val expenseIds = mutableSetOf<String>()

                    for (op in chunk) {
                        if (op.merge) {
                            batch.set(op.ref, op.data, SetOptions.merge())
                        } else {
                            batch.set(op.ref, op.data)
                        }
                        when (op.entityKind) {
                            "batch" -> batchIds.add(op.entityId)
                            "customer" -> customerIds.add(op.entityId)
                            "ledger" -> ledgerIds.add(op.entityId)
                            "supplier" -> supplierIds.add(op.entityId)
                            "purchase" -> purchaseIds.add(op.entityId)
                            "sale" -> saleIds.add(op.entityId)
                            "sale_return" -> saleReturnIds.add(op.entityId)
                            "stock_out" -> stockOutIds.add(op.entityId)
                            "expense" -> expenseIds.add(op.entityId)
                        }
                    }

                    withTimeout(perBatchTimeoutMs) {
                        batch.commit().await()
                    }
                    committedDocs += chunk.size
                    completedBatches++
                    onBatchCheckpoint(
                        TransferCloudBatchCheckpoint(
                            committedDocsCount = chunk.size,
                            batchIds = batchIds,
                            customerIds = customerIds,
                            ledgerIds = ledgerIds,
                            supplierIds = supplierIds,
                            purchaseIds = purchaseIds,
                            saleIds = saleIds,
                            saleReturnIds = saleReturnIds,
                            stockOutIds = stockOutIds,
                            expenseIds = expenseIds
                        )
                    )
                    onProgress(
                        TransferCloudProgress(
                            stage = "records",
                            uploadedDocs = committedDocs,
                            totalDocs = totalPlannedDocs,
                            currentBatch = completedBatches,
                            totalBatches = totalBatches
                        )
                    )
                }
            }

            // Phase C: Product categories
            if (includeCategories) {
                if (shouldStop()) {
                    return TransferCloudUploadReport(
                        uploadedDocs = committedDocs,
                        totalPlannedDocs = totalPlannedDocs,
                        succeeded = false,
                        cancelledByUser = true,
                        failureReason = "Moved remaining records to background sync."
                    )
                }
                val currentBatchNum = completedBatches + 1
                onProgress(
                    TransferCloudProgress(
                        stage = "categories",
                        uploadedDocs = committedDocs,
                        totalDocs = totalPlannedDocs,
                        currentBatch = currentBatchNum,
                        totalBatches = totalBatches
                    )
                )
                val catRes = pushProductCategories(
                    categories = plan.mergedCategories,
                    customized = true,
                    timeoutMs = perBatchTimeoutMs
                )
                if (catRes.isSuccess) {
                    committedDocs += 1
                    completedBatches++
                    onBatchCheckpoint(
                        TransferCloudBatchCheckpoint(
                            committedDocsCount = 1,
                            categoriesCommitted = true
                        )
                    )
                    onProgress(
                        TransferCloudProgress(
                            stage = "categories",
                            uploadedDocs = committedDocs,
                            totalDocs = totalPlannedDocs,
                            currentBatch = completedBatches,
                            totalBatches = totalBatches
                        )
                    )
                } else {
                    val catErr = catRes.exceptionOrNull()
                    val timedOut = catErr is TimeoutCancellationException
                    val reason = if (timedOut) {
                        "Cloud batch $currentBatchNum/$totalBatches timed out after ${perBatchTimeoutMs / 1000}s."
                    } else {
                        com.example.util.FirestoreSyncErrorHelper.classify(catErr).messageEn
                    }
                    return TransferCloudUploadReport(
                        uploadedDocs = committedDocs,
                        totalPlannedDocs = totalPlannedDocs,
                        succeeded = false,
                        timedOut = timedOut,
                        failureReason = reason
                    )
                }
            }

            DataSyncManager.recordSuccess("Synced $committedDocs transferred cloud records")
            TransferCloudUploadReport(
                uploadedDocs = committedDocs,
                totalPlannedDocs = totalPlannedDocs,
                succeeded = true
            )
        } catch (e: TimeoutCancellationException) {
            val failedBatchNum = (completedBatches + 1).coerceAtMost(totalBatches.coerceAtLeast(1))
            val reason = "Cloud upload batch $failedBatchNum of $totalBatches timed out after ${perBatchTimeoutMs / 1000}s. Remaining records are safely saved locally and queued for background sync."
            Log.w(TAG, "pushMergedStoreDataInBatches timeout at batch $failedBatchNum/$totalBatches ($committedDocs/$totalPlannedDocs docs)", e)
            DataSyncManager.recordError(reason, e.stackTraceToString(), e)
            TransferCloudUploadReport(
                uploadedDocs = committedDocs,
                totalPlannedDocs = totalPlannedDocs,
                succeeded = false,
                timedOut = true,
                failureReason = reason
            )
        } catch (e: CancellationException) {
            if (shouldStop()) {
                TransferCloudUploadReport(
                    uploadedDocs = committedDocs,
                    totalPlannedDocs = totalPlannedDocs,
                    succeeded = false,
                    cancelledByUser = true,
                    failureReason = "Paused by user — remaining records queued for background sync."
                )
            } else {
                throw e
            }
        } catch (e: Exception) {
            Log.e(TAG, "pushMergedStoreDataInBatches failed: ${e.message}", e)
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            DataSyncManager.recordError("Transferred cloud sync error: ${friendly.messageEn}", e.stackTraceToString(), e)
            TransferCloudUploadReport(
                uploadedDocs = committedDocs,
                totalPlannedDocs = totalPlannedDocs,
                succeeded = false,
                failureReason = friendly.messageEn
            )
        }
    }

    /**
     * Uploads pending local mutations across ALL store collections together in small,
     * photo-safe, quota-budgeted Firestore WriteBatches (<= 60 ops, <= 350 KB, 25s timeout each).
     *
     * - Interleaves all collections round-robin so Products, Batches, Customers, POS Bills,
     *   Ledger, Expenses, Stock-Out, Suppliers, Purchases, and Returns progress together.
     * - Embeds line items directly inside `sales` docs to save ~80% of Spark daily writes/reads.
     * - Immediately checkpoints every committed batch via [onBatchCommitted].
     * - Stops IMMEDIATELY on the first hard quota error (`RESOURCE_EXHAUSTED`), tripping
     *   [QuotaCircuitBreaker] so the app never hammers Firebase or App Check.
     */
    suspend fun pushPendingRecordsInMixedBatches(
        payload: PendingSyncPayload,
        maxWritesBudget: Int = Int.MAX_VALUE,
        perBatchTimeoutMs: Long = TransferBatchPolicy.BATCH_COMMIT_TIMEOUT_MS,
        onBatchCommitted: suspend (CommittedPendingBatch) -> Unit
    ): PendingBatchSyncResult {
        val firestore = db ?: return PendingBatchSyncResult(
            remainingEntitiesEstimate = payload.totalPendingEntities,
            failed = true,
            errorMessage = "Firestore not initialized"
        )

        if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
            val state = QuotaCircuitBreaker.currentState(appContext)
            return PendingBatchSyncResult(
                remainingEntitiesEstimate = payload.totalPendingEntities,
                quotaExceeded = true,
                failed = true,
                errorMessage = state.lastQuotaError ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
            )
        }

        if (payload.totalPendingEntities == 0) {
            return PendingBatchSyncResult()
        }

        data class RawOp(
            val ref: DocumentReference,
            val data: Map<String, Any?> = emptyMap(),
            val merge: Boolean = true,
            val delete: Boolean = false
        )

        data class AtomicUnit(
            val kind: String,
            val id: String,
            val mirrorProductId: String? = null,
            val ops: List<RawOp>,
            val approxBytes: Int,
            val pendingReserveDelta: Double = 0.0,
            val pendingBankDelta: Double = 0.0
        )

        val buckets = mutableListOf<List<AtomicUnit>>()

        val now = com.example.data.sync.CloudClockSyncHelper.nextWriteTimestampMs()

        // 1. Products (+ optional public_catalog mirror kept atomic with product)
        if (payload.products.isNotEmpty()) {
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            val list = payload.products.mapNotNull { product ->
                if (product.id.isBlank()) return@mapNotNull null
                if (product.isDeleted) {
                    val deletedAtMs = product.deletedAt.takeIf { it > 0L } ?: now
                    return@mapNotNull AtomicUnit(
                        kind = "product",
                        id = product.id,
                        ops = listOf(
                            RawOp(
                                ref = firestore.collection("products").document(product.id),
                                data = mapOf(
                                    "id" to product.id,
                                    "isDeleted" to true,
                                    "deletedAt" to deletedAtMs,
                                    "updatedAt" to now,
                                    "serverUpdatedAt" to FieldValue.serverTimestamp()
                                ),
                                merge = true
                            )
                        ),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                    )
                }
                val safeImage = TransferBatchPolicy.sanitizeInlineMediaForCloud(product.imageUri)
                val safeProd = if (safeImage == product.imageUri) product else product.copy(imageUri = safeImage)
                val ops = mutableListOf(
                    RawOp(
                        ref = firestore.collection("products").document(safeProd.id),
                        data = productToMap(safeProd),
                        merge = true
                    )
                )
                var mirrorId: String? = null
                if (safeProd.id in payload.catalogMirrorIds) {
                    mirrorId = safeProd.id
                    ops.add(
                        RawOp(
                            ref = catalogCol.document(safeProd.id),
                            data = com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                product = safeProd,
                                updatedAtValue = FieldValue.serverTimestamp()
                            ),
                            merge = false
                        )
                    )
                }
                AtomicUnit(
                    kind = "product",
                    id = safeProd.id,
                    mirrorProductId = mirrorId,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size +
                        safeProd.imageUri.length * ops.size
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 2. Product Batches
        if (payload.batches.isNotEmpty()) {
            val list = payload.batches.mapNotNull { b ->
                if (b.id.isBlank()) return@mapNotNull null
                AtomicUnit(
                    kind = "batch",
                    id = b.id,
                    ops = listOf(RawOp(firestore.collection("product_batches").document(b.id), batchToMap(b))),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 3. Customers (+ optional shareLink doc)
        if (payload.customers.isNotEmpty()) {
            val list = payload.customers.mapNotNull { c ->
                if (c.id.isBlank()) return@mapNotNull null
                if (c.isDeleted) {
                    val deletedAtMs = c.deletedAt.takeIf { it > 0L } ?: now
                    return@mapNotNull AtomicUnit(
                        kind = "customer",
                        id = c.id,
                        ops = listOf(
                            RawOp(
                                ref = firestore.collection("customers").document(c.id),
                                data = mapOf(
                                    "id" to c.id,
                                    "isDeleted" to true,
                                    "deletedAt" to deletedAtMs,
                                    "updatedAt" to now
                                ),
                                merge = true
                            )
                        ),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                    )
                }
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(c.photoUri)
                val safeCust = if (safePhoto == c.photoUri) c else c.copy(photoUri = safePhoto)
                val ops = mutableListOf(
                    RawOp(firestore.collection("customers").document(safeCust.id), customerToMap(safeCust))
                )
                val token = safeCust.shareToken.trim()
                if (token.isNotBlank()) {
                    ops.add(
                        RawOp(
                            ref = firestore.collection("shareLinks").document(token),
                            data = com.example.util.KhataLinkHelper.buildShareLinkCreateMap(
                                customerId = safeCust.id,
                                customerName = safeCust.name,
                                createdAtValue = FieldValue.serverTimestamp()
                            ),
                            merge = true
                        )
                    )
                }
                AtomicUnit(
                    kind = "customer",
                    id = safeCust.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size + safeCust.photoUri.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 4. Suppliers
        if (payload.suppliers.isNotEmpty()) {
            val list = payload.suppliers.mapNotNull { s ->
                if (s.id.isBlank()) return@mapNotNull null
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(s.photoUri)
                val safeSup = if (safePhoto == s.photoUri) s else s.copy(photoUri = safePhoto)
                AtomicUnit(
                    kind = "supplier",
                    id = safeSup.id,
                    ops = listOf(RawOp(firestore.collection("suppliers").document(safeSup.id), supplierToMap(safeSup))),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeSup.photoUri.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 5. Expenses
        if (payload.expenses.isNotEmpty()) {
            val list = payload.expenses.mapNotNull { exp ->
                if (exp.id.isBlank()) return@mapNotNull null
                val safePhoto = TransferBatchPolicy.sanitizeInlineMediaForCloud(exp.billPhotoUri)
                val safeExp = if (safePhoto == exp.billPhotoUri) exp else exp.copy(billPhotoUri = safePhoto)
                AtomicUnit(
                    kind = "expense",
                    id = safeExp.id,
                    ops = listOf(RawOp(firestore.collection("expenses").document(safeExp.id), expenseToMap(safeExp))),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safeExp.billPhotoUri.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 6. Stock-Out Entries
        if (payload.stockOuts.isNotEmpty()) {
            val list = payload.stockOuts.mapNotNull { so ->
                if (so.id.isBlank()) return@mapNotNull null
                AtomicUnit(
                    kind = "stock_out",
                    id = so.id,
                    ops = listOf(RawOp(firestore.collection("stock_out_entries").document(so.id), stockOutToMap(so))),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 7. Ledger Entries (+ customer public_ledger & khata_accounts mirror with item/payment details and deletions)
        if (payload.ledgerEntries.isNotEmpty()) {
            val list = payload.ledgerEntries.mapNotNull { entry ->
                if (entry.id.isBlank()) return@mapNotNull null
                val isCust = com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)
                val linkedUids = if (isCust) getLinkedUidsForCustomer(entry.partyId) else emptySet()
                if (entry.isDeleted) {
                    val deletedAtMs = entry.deletedAt.takeIf { it > 0L } ?: now
                    val delOps = mutableListOf(
                        RawOp(
                            ref = firestore.collection("ledger_entries").document(entry.id),
                            data = mapOf(
                                "id" to entry.id,
                                "isDeleted" to true,
                                "deletedAt" to deletedAtMs,
                                "updatedAt" to now
                            ),
                            merge = true
                        )
                    )
                    if (isCust) {
                        delOps.add(
                            RawOp(
                                ref = firestore.collection("customers")
                                    .document(entry.partyId)
                                    .collection("public_ledger")
                                    .document(entry.id),
                                delete = true
                            )
                        )
                        if (linkedUids.isNotEmpty()) {
                            val safeEntryId = com.example.util.KhataLinkHelper.sanitizeFirestoreDocId(entry.id)
                            for (uid in linkedUids) {
                                delOps.add(
                                    RawOp(
                                        ref = firestore.collection("khata_accounts")
                                            .document(uid)
                                            .collection("entries")
                                            .document(safeEntryId),
                                        delete = true
                                    )
                                )
                            }
                        }
                    }
                    return@mapNotNull AtomicUnit(
                        kind = "ledger",
                        id = entry.id,
                        ops = delOps,
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * delOps.size
                    )
                }
                val ledgerMap = ledgerEntryToMap(entry)
                val ops = mutableListOf(
                    RawOp(firestore.collection("ledger_entries").document(entry.id), ledgerMap)
                )
                if (isCust) {
                    val mirrorDetails = payload.ledgerMirrorDetailsByEntryId[entry.id]
                    ops.add(
                        RawOp(
                            firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            buildPublicLedgerEntryMap(entry, mirrorDetails)
                        )
                    )
                    if (linkedUids.isNotEmpty()) {
                        val (safeEntryId, privatePayload) = buildPrivateKhataEntryPair(entry, mirrorDetails)
                        for (uid in linkedUids) {
                            ops.add(
                                RawOp(
                                    firestore.collection("khata_accounts")
                                        .document(uid)
                                        .collection("entries")
                                        .document(safeEntryId),
                                    privatePayload
                                )
                            )
                        }
                    }
                }
                AtomicUnit(
                    kind = "ledger",
                    id = entry.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 8. Purchases (embeds items array inside purchases doc + purchase_items for legacy compatibility)
        if (payload.purchasesWithItems.isNotEmpty()) {
            val list = payload.purchasesWithItems.mapNotNull { (purch, items) ->
                if (purch.id.isBlank()) return@mapNotNull null
                val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(
                    raw = purch.billPhotosJson,
                    maxChars = TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS
                )
                val safePurch = if (safePhotos == purch.billPhotosJson) purch else purch.copy(billPhotosJson = safePhotos)
                val ops = mutableListOf(
                    RawOp(firestore.collection("purchases").document(safePurch.id), purchaseToMap(safePurch, items))
                )
                for (pi in items) {
                    if (pi.id.isNotBlank()) {
                        ops.add(
                            RawOp(
                                firestore.collection("purchase_items").document(pi.id),
                                purchaseItemToMap(pi, safePurch.id)
                            )
                        )
                    }
                }
                AtomicUnit(
                    kind = "purchase",
                    id = safePurch.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size +
                        safePurch.billPhotosJson.length +
                        items.size * 220
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 9. Sale Returns (embeds line items inside sales_returns doc + return_items for legacy compatibility)
        if (payload.returnsWithItems.isNotEmpty()) {
            val list = payload.returnsWithItems.mapNotNull { (ret, items) ->
                if (ret.id.isBlank()) return@mapNotNull null
                val ops = mutableListOf(
                    RawOp(firestore.collection("sales_returns").document(ret.id), saleReturnToMap(ret, items))
                )
                for (ri in items) {
                    if (ri.id.isNotBlank()) {
                        ops.add(
                            RawOp(
                                firestore.collection("return_items").document(ri.id),
                                returnItemToMap(ri, ret.id)
                            )
                        )
                    }
                }
                AtomicUnit(
                    kind = "return",
                    id = ret.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size + items.size * 220
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 10. POS Sales (with embedded line items -> 1 write per bill!)
        if (payload.salesWithItems.isNotEmpty()) {
            val list = payload.salesWithItems.mapNotNull { (sale, items) ->
                if (sale.id.isBlank()) return@mapNotNull null
                val op = if (sale.isDeleted) {
                    val deletedAtMs = sale.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("sales").document(sale.id),
                        data = mapOf(
                            "id" to sale.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(firestore.collection("sales").document(sale.id), saleToMap(sale, items))
                }
                AtomicUnit(
                    kind = "sale",
                    id = sale.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES +
                        if (sale.isDeleted) 0 else items.size * 260
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 11. Held Bills (embedded items -> /held_bills ONLY, never /sales)
        if (payload.heldBillsWithItems.isNotEmpty()) {
            val list = payload.heldBillsWithItems.mapNotNull { (held, items) ->
                if (held.id.isBlank()) return@mapNotNull null
                AtomicUnit(
                    kind = "held_bill",
                    id = held.id,
                    ops = listOf(
                        RawOp(
                            ref = firestore.collection("held_bills").document(held.id),
                            data = heldBillToMap(held, items),
                            merge = false
                        )
                    ),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + items.size * 260
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 12. Cash Register (Galla) Closings
        if (payload.cashClosings.isNotEmpty()) {
            val list = payload.cashClosings.mapNotNull { closing ->
                if (closing.id.isBlank()) return@mapNotNull null
                val op = if (closing.isDeleted) {
                    val deletedAtMs = closing.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("cash_register_closings").document(closing.id),
                        data = mapOf(
                            "id" to closing.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("cash_register_closings").document(closing.id),
                        data = cashRegisterClosingToMap(closing),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "cash_closing",
                    id = closing.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + closing.denominationsJson.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 13. Cash Drawer Movements
        if (payload.cashMovements.isNotEmpty()) {
            val list = payload.cashMovements.mapNotNull { mv ->
                if (mv.id.isBlank()) return@mapNotNull null
                val op = if (mv.isDeleted) {
                    val deletedAtMs = mv.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("cash_drawer_movements").document(mv.id),
                        data = mapOf(
                            "id" to mv.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("cash_drawer_movements").document(mv.id),
                        data = cashDrawerMovementToMap(mv),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "cash_movement",
                    id = mv.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 14. Reward Coupons
        if (payload.rewardCoupons.isNotEmpty()) {
            val list = payload.rewardCoupons.mapNotNull { coupon ->
                if (coupon.id.isBlank()) return@mapNotNull null
                val op = if (coupon.isDeleted) {
                    val deletedAtMs = coupon.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("reward_coupons").document(coupon.id),
                        data = mapOf(
                            "id" to coupon.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("reward_coupons").document(coupon.id),
                        data = rewardCouponToMap(coupon),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "reward_coupon",
                    id = coupon.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 15. Loyalty Transactions
        if (payload.loyaltyTransactions.isNotEmpty()) {
            val list = payload.loyaltyTransactions.mapNotNull { tx ->
                if (tx.id.isBlank()) return@mapNotNull null
                val op = if (tx.isDeleted) {
                    val deletedAtMs = tx.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("loyalty_transactions").document(tx.id),
                        data = mapOf(
                            "id" to tx.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("loyalty_transactions").document(tx.id),
                        data = loyaltyTransactionToMap(tx),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "loyalty_tx",
                    id = tx.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 16. Shop 2 Stock Transfers (embedded items array inside stock_transfers doc)
        if (payload.stockTransfers.isNotEmpty()) {
            val list = payload.stockTransfers.mapNotNull { st ->
                if (st.id.isBlank()) return@mapNotNull null
                val op = if (st.isDeleted) {
                    val deletedAtMs = st.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("stock_transfers").document(st.id),
                        data = mapOf(
                            "id" to st.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("stock_transfers").document(st.id),
                        data = stockTransferToMap(st),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "stock_transfer",
                    id = st.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + st.itemsJson.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 17. Shop 2 Payments
        if (payload.shop2Payments.isNotEmpty()) {
            val list = payload.shop2Payments.mapNotNull { pay ->
                if (pay.id.isBlank()) return@mapNotNull null
                val op = if (pay.isDeleted) {
                    val deletedAtMs = pay.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("shop2_payments").document(pay.id),
                        data = mapOf(
                            "id" to pay.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("shop2_payments").document(pay.id),
                        data = shop2PaymentToMap(pay),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "shop2_payment",
                    id = pay.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 18. Shop 2 Short/Damaged Items
        if (payload.shop2Shortages.isNotEmpty()) {
            val list = payload.shop2Shortages.mapNotNull { sh ->
                if (sh.id.isBlank()) return@mapNotNull null
                val op = if (sh.isDeleted) {
                    val deletedAtMs = sh.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("shop2_shortages").document(sh.id),
                        data = mapOf(
                            "id" to sh.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("shop2_shortages").document(sh.id),
                        data = shop2ShortageToMap(sh),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "shop2_shortage",
                    id = sh.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 19. Shop 2 Charges (Opening Due & Money Given)
        if (payload.shop2Charges.isNotEmpty()) {
            val list = payload.shop2Charges.mapNotNull { ch ->
                if (ch.id.isBlank()) return@mapNotNull null
                val op = if (ch.isDeleted) {
                    val deletedAtMs = ch.deletedAt.takeIf { it > 0L } ?: now
                    RawOp(
                        ref = firestore.collection("shop2_charges").document(ch.id),
                        data = mapOf(
                            "id" to ch.id,
                            "isDeleted" to true,
                            "deletedAt" to deletedAtMs,
                            "updatedAt" to now
                        ),
                        merge = true
                    )
                } else {
                    RawOp(
                        ref = firestore.collection("shop2_charges").document(ch.id),
                        data = shop2ChargeToMap(ch),
                        merge = true
                    )
                }
                AtomicUnit(
                    kind = "shop2_charge",
                    id = ch.id,
                    ops = listOf(op),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 20. Employees
        if (payload.employees.isNotEmpty()) {
            val list = payload.employees.mapNotNull { emp ->
                if (emp.id.isBlank()) return@mapNotNull null
                val data = mapOf(
                    "name" to emp.name,
                    "email" to emp.email,
                    "phone" to emp.phone,
                    "pin" to emp.pin,
                    "role" to emp.role,
                    "designation" to emp.designation,
                    "salaryType" to emp.salaryType,
                    "baseSalary" to emp.baseSalary,
                    "joiningDate" to emp.joiningDate,
                    "address" to emp.address,
                    "emergencyContact" to emp.emergencyContact,
                    "notes" to emp.notes,
                    "canMakeSales" to emp.canMakeSales,
                    "canViewCostPrice" to emp.canViewCostPrice,
                    "canManageInventory" to emp.canManageInventory,
                    "canViewKhata" to emp.canViewKhata,
                    "canManageExpenses" to emp.canManageExpenses,
                    "canViewReports" to emp.canViewReports,
                    "canAccessSettings" to emp.canAccessSettings,
                    "canGiveDiscount" to emp.canGiveDiscount,
                    "canDeleteSales" to emp.canDeleteSales,
                    "isActive" to emp.isActive,
                    "createdAt" to emp.createdAt,
                    "updatedAt" to now
                )
                AtomicUnit(
                    kind = "employee",
                    id = emp.id,
                    ops = listOf(RawOp(firestore.collection("employees").document(emp.id), data, merge = true)),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 21. Employee Attendance
        if (payload.employeeAttendances.isNotEmpty()) {
            val list = payload.employeeAttendances.mapNotNull { att ->
                if (att.id.isBlank()) return@mapNotNull null
                val data = mapOf(
                    "employeeId" to att.employeeId,
                    "employeeName" to att.employeeName,
                    "date" to att.date,
                    "status" to att.status,
                    "checkInTime" to att.checkInTime,
                    "checkOutTime" to att.checkOutTime,
                    "note" to att.note,
                    "updatedAt" to now
                )
                AtomicUnit(
                    kind = "employee_attendance",
                    id = att.id,
                    ops = listOf(RawOp(firestore.collection("employee_attendance").document(att.id), data, merge = true)),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 22. Employee Salary Dues
        if (payload.employeeSalaryDues.isNotEmpty()) {
            val list = payload.employeeSalaryDues.mapNotNull { due ->
                if (due.id.isBlank()) return@mapNotNull null
                val data = mapOf(
                    "employeeId" to due.employeeId,
                    "employeeName" to due.employeeName,
                    "monthYear" to due.monthYear,
                    "amount" to due.amount,
                    "calculatedDate" to due.calculatedDate,
                    "status" to due.status,
                    "updatedAt" to now
                )
                AtomicUnit(
                    kind = "employee_salary_due",
                    id = due.id,
                    ops = listOf(RawOp(firestore.collection("employee_salary_dues").document(due.id), data, merge = true)),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 23. Employee Salary Payments
        if (payload.employeeSalaryPayments.isNotEmpty()) {
            val list = payload.employeeSalaryPayments.mapNotNull { pay ->
                if (pay.id.isBlank()) return@mapNotNull null
                val data = mapOf(
                    "employeeId" to pay.employeeId,
                    "employeeName" to pay.employeeName,
                    "amount" to pay.amount,
                    "paymentDate" to pay.paymentDate,
                    "paymentMode" to pay.paymentMode,
                    "note" to pay.note,
                    "updatedAt" to now
                )
                AtomicUnit(
                    kind = "employee_salary_payment",
                    id = pay.id,
                    ops = listOf(RawOp(firestore.collection("employee_salary_payments").document(pay.id), data, merge = true)),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 24. Employee Advances
        if (payload.employeeAdvances.isNotEmpty()) {
            val list = payload.employeeAdvances.mapNotNull { adv ->
                if (adv.id.isBlank()) return@mapNotNull null
                val data = mapOf(
                    "employeeId" to adv.employeeId,
                    "employeeName" to adv.employeeName,
                    "amount" to adv.amount,
                    "date" to adv.date,
                    "note" to adv.note,
                    "status" to adv.status,
                    "updatedAt" to now
                )
                AtomicUnit(
                    kind = "employee_advance",
                    id = adv.id,
                    ops = listOf(RawOp(firestore.collection("employee_advances").document(adv.id), data, merge = true)),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // Cash ledger entries are NOT included in mixed WriteBatch; they sync via idempotent
        // Firestore transactions below so offline retries never double-increment cash_balances/main.
        val dedupedCashLedgers = payload.cashLedgers
            .filter { it.id.isNotBlank() }
            .associateBy { it.id }
            .values
            .toList()

        val interleaved = QuotaBudgetEngine.interleaveRoundRobin(
            buckets = buckets,
            slicePerBucket = QuotaBudgetEngine.DEFAULT_INTERLEAVE_SLICE
        )
        val totalEntities = interleaved.size + dedupedCashLedgers.size
        val (chunks, _) = QuotaBudgetEngine.chunkWithWriteBudget(
            items = interleaved,
            remainingWriteBudget = Int.MAX_VALUE,
            opsOf = { it.ops.size },
            bytesOf = { it.approxBytes },
            maxOpsPerBatch = TransferBatchPolicy.PACED_BATCH_MAX_OPS,
            maxBytesPerBatch = TransferBatchPolicy.PACED_BATCH_MAX_BYTES
        )

        var committedWrites = 0
        var committedEntities = 0
        var lastAttemptedCollections = ""

        try {
            ensureNetworkEnabled()

            // First sync pending cash_ledger items idempotently via Firestore runTransaction
            if (dedupedCashLedgers.isNotEmpty()) {
                val cashChunks = dedupedCashLedgers.chunked(TransferBatchPolicy.PACED_BATCH_MAX_OPS)
                for ((cashIdx, cashChunk) in cashChunks.withIndex()) {
                    if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                        return PendingBatchSyncResult(
                            committedWrites = committedWrites,
                            committedEntities = committedEntities,
                            remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                            quotaExceeded = true,
                            failed = true,
                            errorMessage = QuotaCircuitBreaker.currentState(appContext).lastQuotaError
                        )
                    }
                    lastAttemptedCollections = "cash_ledger, cash_balances"
                    val txBalances = withTimeout(perBatchTimeoutMs) {
                        commitCashLedgerAndBalanceBatch(
                            entries = cashChunk,
                            updatedByName = ""
                        ).getOrThrow()
                    }
                    val opsUsed = cashChunk.size + 1
                    committedWrites += opsUsed
                    committedEntities += cashChunk.size
                    onBatchCommitted(
                        CommittedPendingBatch(
                            cashLedgerIds = cashChunk.map { it.id }.toSet(),
                            writeOpsCount = opsUsed,
                            committedCashBalances = txBalances
                        )
                    )
                    if (cashIdx < cashChunks.lastIndex || chunks.isNotEmpty()) {
                        delay(TransferBatchPolicy.PACED_BATCH_PAUSE_MS)
                    }
                }
            }

            for ((chunkIdx, chunk) in chunks.withIndex()) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return PendingBatchSyncResult(
                        committedWrites = committedWrites,
                        committedEntities = committedEntities,
                        remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                        quotaExceeded = true,
                        failed = true,
                        errorMessage = QuotaCircuitBreaker.currentState(appContext).lastQuotaError
                    )
                }

                val batch = firestore.batch()
                var batchOps = 0
                for (unit in chunk) {
                    for (op in unit.ops) {
                        when {
                            op.delete -> batch.delete(op.ref)
                            op.merge -> batch.set(op.ref, op.data, SetOptions.merge())
                            else -> batch.set(op.ref, op.data)
                        }
                        batchOps++
                    }
                }

                lastAttemptedCollections = chunk
                    .flatMap { it.ops }
                    .map { it.ref.parent.id }
                    .distinct()
                    .joinToString(", ")

                withTimeout(perBatchTimeoutMs) {
                    batch.commit().await()
                }

                committedWrites += batchOps
                committedEntities += chunk.size

                val committed = CommittedPendingBatch(
                    productIds = chunk.filter { it.kind == "product" }.map { it.id }.toSet(),
                    mirroredCatalogProductIds = chunk.mapNotNull { it.mirrorProductId }.toSet(),
                    batchIds = chunk.filter { it.kind == "batch" }.map { it.id }.toSet(),
                    customerIds = chunk.filter { it.kind == "customer" }.map { it.id }.toSet(),
                    saleIds = chunk.filter { it.kind == "sale" }.map { it.id }.toSet(),
                    heldBillIds = chunk.filter { it.kind == "held_bill" }.map { it.id }.toSet(),
                    expenseIds = chunk.filter { it.kind == "expense" }.map { it.id }.toSet(),
                    ledgerIds = chunk.filter { it.kind == "ledger" }.map { it.id }.toSet(),
                    stockOutIds = chunk.filter { it.kind == "stock_out" }.map { it.id }.toSet(),
                    supplierIds = chunk.filter { it.kind == "supplier" }.map { it.id }.toSet(),
                    purchaseIds = chunk.filter { it.kind == "purchase" }.map { it.id }.toSet(),
                    returnIds = chunk.filter { it.kind == "return" }.map { it.id }.toSet(),
                    cashClosingIds = chunk.filter { it.kind == "cash_closing" }.map { it.id }.toSet(),
                    cashMovementIds = chunk.filter { it.kind == "cash_movement" }.map { it.id }.toSet(),
                    cashLedgerIds = emptySet(),
                    rewardCouponIds = chunk.filter { it.kind == "reward_coupon" }.map { it.id }.toSet(),
                    loyaltyTransactionIds = chunk.filter { it.kind == "loyalty_tx" }.map { it.id }.toSet(),
                    stockTransferIds = chunk.filter { it.kind == "stock_transfer" }.map { it.id }.toSet(),
                    shop2PaymentIds = chunk.filter { it.kind == "shop2_payment" }.map { it.id }.toSet(),
                    shop2ShortageIds = chunk.filter { it.kind == "shop2_shortage" }.map { it.id }.toSet(),
                    shop2ChargeIds = chunk.filter { it.kind == "shop2_charge" }.map { it.id }.toSet(),
                    employeeIds = chunk.filter { it.kind == "employee" }.map { it.id }.toSet(),
                    employeeAttendanceIds = chunk.filter { it.kind == "employee_attendance" }.map { it.id }.toSet(),
                    employeeSalaryDueIds = chunk.filter { it.kind == "employee_salary_due" }.map { it.id }.toSet(),
                    employeeSalaryPaymentIds = chunk.filter { it.kind == "employee_salary_payment" }.map { it.id }.toSet(),
                    employeeAdvanceIds = chunk.filter { it.kind == "employee_advance" }.map { it.id }.toSet(),
                    writeOpsCount = batchOps
                )
                onBatchCommitted(committed)

                if (chunkIdx < chunks.lastIndex) {
                    delay(TransferBatchPolicy.PACED_BATCH_PAUSE_MS)
                }
            }

            return PendingBatchSyncResult(
                committedWrites = committedWrites,
                committedEntities = committedEntities,
                remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                budgetReached = false,
                quotaExceeded = false,
                failed = false
            )
        } catch (e: TimeoutCancellationException) {
            val msg = "Sync batch timed out after ${perBatchTimeoutMs / 1000}s ($committedEntities/$totalEntities uploaded). Remaining records stay safely queued."
            Log.w(TAG, msg, e)
            DataSyncManager.recordError(
                errorMsg = msg,
                details = e.stackTraceToString(),
                error = e,
                collectionName = lastAttemptedCollections,
                operation = "batch_commit"
            )
            return PendingBatchSyncResult(
                committedWrites = committedWrites,
                committedEntities = committedEntities,
                remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                failed = true,
                errorMessage = msg
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isHardQuota = QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)
            if (isHardQuota) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val rawSummary = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            val errCode = (e as? FirebaseFirestoreException)?.code?.name.orEmpty()
            val isBillingErr = DefaultDbPreflightResult.isBillingErrorMessage(errCode, rawSummary)
            if (isBillingErr) {
                com.example.ui.screens.StorePreferences.setDefaultDbPreflightOutcome(
                    context = appContext,
                    tested = true,
                    passed = false,
                    billingBlocked = true,
                    message = "STOPPED — Billing Required ($errCode): $rawSummary"
                )
            }
            Log.w(TAG, "pushPendingRecordsInMixedBatches stopped (quota=$isHardQuota, billing=$isBillingErr, collections=$lastAttemptedCollections): $rawSummary")
            DataSyncManager.recordError(
                errorMsg = rawSummary,
                details = e.stackTraceToString(),
                error = e,
                collectionName = lastAttemptedCollections,
                operation = "batch_commit"
            )
            return PendingBatchSyncResult(
                committedWrites = committedWrites,
                committedEntities = committedEntities,
                remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                quotaExceeded = isHardQuota,
                failed = true,
                errorMessage = rawSummary
            )
        }
    }

    /**
     * Fetches legacy `sale_items` documents ONLY for specific cloud `sales` that lacked
     * an embedded `items` array, avoiding an unbounded full-collection `sale_items` listener.
     */
    suspend fun fetchSaleItemsForSaleIds(saleIds: List<String>): Result<List<SaleItem>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        if (saleIds.isEmpty()) return Result.success(emptyList())
        if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
            return Result.failure(IllegalStateException("Quota paused"))
        }
        return try {
            val results = mutableListOf<SaleItem>()
            for (chunk in saleIds.distinct().chunked(30)) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val snap = withTimeout(12_000L) {
                    firestore.collection("sale_items")
                        .whereIn("saleId", chunk)
                        .getQueryTracked(appContext, "sale_items", Source.SERVER)
                }
                for (doc in snap.documents) {
                    docToSaleItem(doc)?.let { results.add(it) }
                }
            }
            Result.success(results)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    /**
     * Fetches legacy `return_items` documents ONLY for specific cloud `sales_returns` that lacked
     * an embedded `items` array, avoiding an unbounded full-collection `return_items` listener.
     */
    suspend fun fetchReturnItemsForReturnIds(returnIds: List<String>): Result<List<ReturnItem>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        if (returnIds.isEmpty()) return Result.success(emptyList())
        if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
            return Result.failure(IllegalStateException("Quota paused"))
        }
        return try {
            val results = mutableListOf<ReturnItem>()
            for (chunk in returnIds.distinct().chunked(30)) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) break
                val snap = withTimeout(12_000L) {
                    firestore.collection("return_items")
                        .whereIn("returnId", chunk)
                        .getQueryTracked(appContext, "return_items", Source.SERVER)
                }
                for (doc in snap.documents) {
                    docToReturnItem(doc)?.let { results.add(it) }
                }
            }
            Result.success(results)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    /**
     * One-time paginated historical catch-up for POS sales older than [cutoffMillis].
     * Reads in cursor pages and stops immediately if the Spark quota circuit breaker trips.
     */
    suspend fun fetchHistoricalSalesBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<Sale>, List<SaleItem>) -> Unit
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        var total = 0
        var lastDoc: DocumentSnapshot? = null
        return try {
            while (true) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
                }
                var query = firestore.collection("sales")
                    .whereLessThan("datetime", cutoffMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = withTimeout(15_000L) {
                    query.getQueryTracked(appContext, "sales_history", Source.SERVER)
                }
                if (snap.isEmpty) break
                val sales = mutableListOf<Sale>()
                val embeddedItems = mutableListOf<SaleItem>()
                for (doc in snap.documents) {
                    docToSale(doc)?.let { sale ->
                        sales.add(sale)
                        if (!sale.isDeleted) {
                            embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                        }
                    }
                }
                if (sales.isNotEmpty()) {
                    onPage(sales, embeddedItems)
                    total += sales.size
                }
                lastDoc = snap.documents.last()
                if (snap.documents.size < pageSize) break
            }
            Result.success(total)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchHistoricalLedgerBefore(
        cutoffMillis: Long,
        pageSize: Long = 250L,
        onPage: suspend (List<LedgerEntry>) -> Unit
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        var total = 0
        var lastDoc: DocumentSnapshot? = null
        return try {
            while (true) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
                }
                var query = firestore.collection("ledger_entries")
                    .whereLessThan("datetime", cutoffMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = withTimeout(15_000L) { query.getQueryTracked(appContext, "ledger_history", Source.SERVER) }
                if (snap.isEmpty) break
                val list = snap.documents.mapNotNull { docToLedgerEntry(it) }
                if (list.isNotEmpty()) {
                    onPage(list)
                    total += list.size
                }
                lastDoc = snap.documents.last()
                if (snap.documents.size < pageSize) break
            }
            Result.success(total)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchHistoricalPurchasesBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<Purchase>) -> Unit
    ): Result<Int> = fetchHistoricalPurchasesWithItemsBefore(cutoffMillis, pageSize) { purchasesPage, _ ->
        onPage(purchasesPage)
    }

    suspend fun fetchHistoricalPurchasesWithItemsBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<Purchase>, List<PurchaseItem>) -> Unit
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        var total = 0
        var lastDoc: DocumentSnapshot? = null
        return try {
            while (true) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
                }
                var query = firestore.collection("purchases")
                    .whereLessThan("datetime", cutoffMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = withTimeout(15_000L) { query.getQueryTracked(appContext, "purchases_history", Source.SERVER) }
                if (snap.isEmpty) break
                val list = mutableListOf<Purchase>()
                val embeddedItems = mutableListOf<PurchaseItem>()
                for (doc in snap.documents) {
                    val purchase = docToPurchase(doc) ?: continue
                    list.add(purchase)
                    embeddedItems.addAll(
                        FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purchase.id)
                    )
                }
                if (list.isNotEmpty()) {
                    onPage(list, embeddedItems)
                    total += list.size
                }
                lastDoc = snap.documents.last()
                if (snap.documents.size < pageSize) break
            }
            Result.success(total)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchHistoricalStockOutsBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<StockOutEntry>) -> Unit
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        var total = 0
        var lastDoc: DocumentSnapshot? = null
        return try {
            while (true) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
                }
                var query = firestore.collection("stock_out_entries")
                    .whereLessThan("datetime", cutoffMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = withTimeout(15_000L) { query.getQueryTracked(appContext, "stock_out_history", Source.SERVER) }
                if (snap.isEmpty) break
                val list = snap.documents.mapNotNull { docToStockOut(it) }
                if (list.isNotEmpty()) {
                    onPage(list)
                    total += list.size
                }
                lastDoc = snap.documents.last()
                if (snap.documents.size < pageSize) break
            }
            Result.success(total)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchHistoricalSaleReturnsBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<SaleReturn>) -> Unit
    ): Result<Int> = fetchHistoricalSaleReturnsWithItemsBefore(cutoffMillis, pageSize) { returnsPage, _ ->
        onPage(returnsPage)
    }

    suspend fun fetchHistoricalSaleReturnsWithItemsBefore(
        cutoffMillis: Long,
        pageSize: Long = 200L,
        onPage: suspend (List<SaleReturn>, List<ReturnItem>) -> Unit
    ): Result<Int> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        var total = 0
        var lastDoc: DocumentSnapshot? = null
        return try {
            while (true) {
                if (QuotaCircuitBreaker.isQuotaPaused(appContext)) {
                    return Result.failure(IllegalStateException("Paused: Firebase daily quota exceeded"))
                }
                var query = firestore.collection("sales_returns")
                    .whereLessThan("datetime", cutoffMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = withTimeout(15_000L) { query.getQueryTracked(appContext, "sales_returns_history", Source.SERVER) }
                if (snap.isEmpty) break
                val returnsList = mutableListOf<SaleReturn>()
                val embeddedItems = mutableListOf<ReturnItem>()
                for (doc in snap.documents) {
                    docToSaleReturn(doc)?.let { ret ->
                        returnsList.add(ret)
                        embeddedItems.addAll(extractEmbeddedReturnItems(doc, ret.id))
                    }
                }
                if (returnsList.isNotEmpty()) {
                    onPage(returnsList, embeddedItems)
                    total += returnsList.size
                }
                lastDoc = snap.documents.last()
                if (snap.documents.size < pageSize) break
            }
            Result.success(total)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Daily Cash Register (Galla), Drawer Movements, Reward Coupons & Loyalty Tx
    // -------------------------------------------------------------------------

    private fun cashRegisterClosingToMap(closing: CashRegisterClosing): Map<String, Any?> = linkedMapOf(
        "id" to closing.id,
        "shiftDate" to closing.shiftDate,
        "openedAt" to closing.openedAt,
        "closedAt" to closing.closedAt,
        "openingFloat" to closing.openingFloat,
        "expectedCash" to closing.expectedCash,
        "countedCash" to closing.countedCash,
        "variance" to closing.variance,
        "cashSalesTotal" to closing.cashSalesTotal,
        "upiSalesTotal" to closing.upiSalesTotal,
        "creditSalesTotal" to closing.creditSalesTotal,
        "khataCashCollected" to closing.khataCashCollected,
        "cashRefundsTotal" to closing.cashRefundsTotal,
        "cashExpensesTotal" to closing.cashExpensesTotal,
        "cashPurchasesTotal" to closing.cashPurchasesTotal,
        "cashPayrollTotal" to closing.cashPayrollTotal,
        "cashAddedTotal" to closing.cashAddedTotal,
        "cashDroppedTotal" to closing.cashDroppedTotal,
        "retainedFloatForNextDay" to closing.retainedFloatForNextDay,
        "handedOverAmount" to closing.handedOverAmount,
        "customerAdvanceCashTotal" to closing.customerAdvanceCashTotal,
        "supplierRefundCashTotal" to closing.supplierRefundCashTotal,
        "udharGivenTotal" to closing.udharGivenTotal,
        "advanceReturnedTotal" to closing.advanceReturnedTotal,
        "personalWithdrawalTotal" to closing.personalWithdrawalTotal,
        "bankDepositTotal" to closing.bankDepositTotal,
        "upiExpensesTotal" to closing.upiExpensesTotal,
        "upiPurchasesTotal" to closing.upiPurchasesTotal,
        "denominationsJson" to closing.denominationsJson.take(4000),
        "closedByStaffId" to closing.closedByStaffId.take(160),
        "closedByStaffName" to closing.closedByStaffName.take(200),
        "deviceId" to closing.deviceId.take(160),
        "deviceName" to closing.deviceName.take(200),
        "notes" to closing.notes.take(2000),
        "shiftId" to closing.shiftId.take(160),
        "movedToReserveAmount" to closing.movedToReserveAmount,
        "varianceReason" to closing.varianceReason.take(200),
        "explainedDifferenceAmount" to closing.explainedDifferenceAmount,
        "manualCreditGoodsTotal" to closing.manualCreditGoodsTotal,
        "shop2CashOutTotal" to closing.shop2CashOutTotal,
        "isDeleted" to closing.isDeleted,
        "deletedAt" to closing.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun cashDrawerMovementToMap(mv: CashDrawerMovement): Map<String, Any?> = linkedMapOf(
        "id" to mv.id,
        "datetime" to mv.datetime,
        "type" to mv.type,
        "amount" to mv.amount,
        "note" to mv.note.take(2000),
        "customerId" to mv.customerId.take(160),
        "customerName" to mv.customerName.take(200),
        "linkedLedgerId" to mv.linkedLedgerId.take(160),
        "staffId" to mv.staffId.take(160),
        "staffName" to mv.staffName.take(200),
        "deviceId" to mv.deviceId.take(160),
        "deviceName" to mv.deviceName.take(200),
        "pocket" to mv.pocket.trim().uppercase().ifBlank { "DRAWER" },
        "targetPocket" to mv.targetPocket.trim().uppercase(),
        "shiftId" to mv.shiftId.take(160),
        "sourceRef" to mv.sourceRef.take(160),
        "isDeleted" to mv.isDeleted,
        "deletedAt" to mv.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun cashLedgerEntryToMap(entry: CashLedgerEntry): Map<String, Any?> = linkedMapOf(
        "id" to entry.id.take(160),
        "pocket" to entry.pocket.trim().uppercase().ifBlank { "DRAWER" },
        "direction" to entry.direction.trim().uppercase().ifBlank { "IN" },
        "amount" to entry.amount.coerceAtLeast(0.0),
        "type" to entry.type.trim().take(64).ifBlank { "ADJUSTMENT" },
        "note" to entry.note.take(2000),
        "shiftId" to entry.shiftId.take(160),
        "createdAt" to entry.createdAt,
        "createdByName" to entry.createdByName.take(200),
        "sourceRef" to entry.sourceRef.take(160),
        "isDeleted" to entry.isDeleted,
        "deletedAt" to entry.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private data class PreparedCashLedgerTx(
        val dedupedEntries: List<CashLedgerEntry>,
        val existingById: Map<String, CashLedgerEntry?>,
        val currentBalances: CashBalancesEntity?,
        val balExists: Boolean
    )

    private fun readCashLedgerTxState(
        firestore: FirebaseFirestore,
        tx: Transaction,
        entries: List<CashLedgerEntry>
    ): PreparedCashLedgerTx {
        val dedupedMap = linkedMapOf<String, CashLedgerEntry>()
        for (entry in entries) {
            if (entry.id.isNotBlank()) {
                dedupedMap[entry.id] = entry
            }
        }
        val deduped = dedupedMap.values.toList()
        val existingById = linkedMapOf<String, CashLedgerEntry?>()
        for (entry in deduped) {
            val snap = tx.getDocumentTracked(
                appContext,
                firestore.collection("cash_ledger").document(entry.id),
                "cash_ledger/${entry.id}"
            )
            existingById[entry.id] = if (snap.exists()) FirestoreDocMappers.docToCashLedgerEntry(snap) else null
        }
        val balSnap = tx.getDocumentTracked(
            appContext,
            firestore.collection("cash_balances").document("main"),
            "cash_balances/main"
        )
        val currentBal = if (balSnap.exists()) FirestoreDocMappers.docToCashBalances(balSnap) else null
        return PreparedCashLedgerTx(
            dedupedEntries = deduped,
            existingById = existingById,
            currentBalances = currentBal,
            balExists = balSnap.exists()
        )
    }

    private fun writeCashLedgerTxState(
        firestore: FirebaseFirestore,
        tx: Transaction,
        prepared: PreparedCashLedgerTx,
        incomingEntries: List<CashLedgerEntry>,
        updatedByName: String,
        reserveOpeningSet: Boolean? = null,
        bankOpeningSet: Boolean? = null
    ): CashBalancesEntity? {
        if (prepared.dedupedEntries.isEmpty() && reserveOpeningSet == null && bankOpeningSet == null) {
            return prepared.currentBalances
        }
        val nowMs = System.currentTimeMillis()
        val oldBal = prepared.currentBalances
        val oldReserveOpen = oldBal?.reserveOpeningSet == true
        val oldBankOpen = oldBal?.bankOpeningSet == true

        val delta = com.example.util.CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = prepared.existingById,
            incomingEntries = prepared.dedupedEntries,
            reserveOpeningAlreadySet = oldReserveOpen,
            bankOpeningAlreadySet = oldBankOpen
        )

        var resOpenInTx = oldReserveOpen
        var bankOpenInTx = oldBankOpen
        for (entry in prepared.dedupedEntries) {
            val existing = prepared.existingById[entry.id]
            val ref = firestore.collection("cash_ledger").document(entry.id)
            if (entry.isDeleted) {
                if (existing != null && !existing.isDeleted) {
                    val delAt = entry.deletedAt.takeIf { it > 0L } ?: nowMs
                    tx.set(
                        ref,
                        mapOf(
                            "id" to entry.id,
                            "isDeleted" to true,
                            "deletedAt" to delAt,
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                }
                continue
            }

            val pocketUpper = entry.pocket.trim().uppercase(Locale.ROOT)
            val isOpening = entry.type.equals("OPENING_BALANCE", ignoreCase = true) ||
                entry.id == com.example.util.CashLedgerIds.openingBalance(com.example.util.CashPocket.RESERVE) ||
                entry.id == com.example.util.CashLedgerIds.openingBalance(com.example.util.CashPocket.BANK)

            if (isOpening) {
                if (existing != null && !existing.isDeleted) continue
                if (pocketUpper == com.example.util.CashPocket.RESERVE.key && resOpenInTx) continue
                if (pocketUpper == com.example.util.CashPocket.BANK.key && bankOpenInTx) continue
                if (pocketUpper == com.example.util.CashPocket.RESERVE.key) resOpenInTx = true
                if (pocketUpper == com.example.util.CashPocket.BANK.key) bankOpenInTx = true
            }

            if (!com.example.util.CashPocketEngine.isSameLedgerContent(existing, entry)) {
                tx.set(ref, cashLedgerEntryToMap(entry), SetOptions.merge())
            }
        }

        val newReserve = com.example.util.BillDiscountCalculator.round2(
            (oldBal?.reserveBalance ?: 0.0) + delta.reserveDelta
        )
        val newBank = com.example.util.BillDiscountCalculator.round2(
            (oldBal?.bankBalance ?: 0.0) + delta.bankDelta
        )
        val finalReserveOpen = (reserveOpeningSet == true) || resOpenInTx
        val finalBankOpen = (bankOpeningSet == true) || bankOpenInTx

        val openingFlagChanged = (finalReserveOpen != oldReserveOpen) || (finalBankOpen != oldBankOpen)
        if (delta.hasChange || !prepared.balExists || openingFlagChanged) {
            val balMap = linkedMapOf<String, Any>(
                "id" to "main",
                "reserveBalance" to newReserve,
                "bankBalance" to newBank,
                "reserveOpeningSet" to finalReserveOpen,
                "bankOpeningSet" to finalBankOpen,
                "updatedAt" to nowMs
            )
            if (updatedByName.isNotBlank()) {
                balMap["updatedByName"] = updatedByName.take(200)
            }
            tx.set(
                firestore.collection("cash_balances").document("main"),
                balMap,
                SetOptions.merge()
            )
            return CashBalancesEntity(
                id = "main",
                reserveBalance = newReserve,
                bankBalance = newBank,
                reserveOpeningSet = finalReserveOpen,
                bankOpeningSet = finalBankOpen,
                updatedAt = nowMs,
                updatedByName = updatedByName.ifBlank { oldBal?.updatedByName.orEmpty() },
                needsSync = false
            )
        }
        return oldBal
    }

    private fun rewardCouponToMap(coupon: RewardCoupon): Map<String, Any?> = mapOf(
        "id" to coupon.id,
        "code" to coupon.code.trim().uppercase(),
        "titleEn" to coupon.titleEn.take(200),
        "titleBn" to coupon.titleBn.take(200),
        "discountType" to coupon.discountType,
        "discountValue" to coupon.discountValue,
        "minBillAmount" to coupon.minBillAmount,
        "maxDiscountAmount" to coupon.maxDiscountAmount,
        "maxTotalUses" to coupon.maxTotalUses,
        "usedCount" to coupon.usedCount,
        "expiryTimestamp" to coupon.expiryTimestamp,
        "isActive" to coupon.isActive,
        "createdAt" to coupon.createdAt,
        "isDeleted" to coupon.isDeleted,
        "deletedAt" to coupon.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun loyaltyTransactionToMap(tx: LoyaltyTransaction): Map<String, Any?> = mapOf(
        "id" to tx.id,
        "customerId" to tx.customerId.take(160),
        "customerName" to tx.customerName.take(200),
        "saleId" to tx.saleId.take(160),
        "type" to tx.type,
        "pointsDelta" to tx.pointsDelta,
        "rupeeValue" to tx.rupeeValue,
        "datetime" to tx.datetime,
        "note" to tx.note.take(2000),
        "staffId" to tx.staffId.take(160),
        "staffName" to tx.staffName.take(200),
        "isDeleted" to tx.isDeleted,
        "deletedAt" to tx.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    suspend fun fetchCashRegisterClosingsInitialSeed(): Result<IncrementalDocBatch<CashRegisterClosing>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("cash_register_closings")
                .getQueryTracked(appContext, "cash_register_closings", Source.SERVER)
            val active = mutableListOf<CashRegisterClosing>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            val observedUpdatedAtMs = mutableListOf<Long>()
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val row = FirestoreDocMappers.docToCashRegisterClosing(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamCashRegisterClosingsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<CashRegisterClosing>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "cash_register_closings", restartReason)
        val registration = firestore.collection("cash_register_closings")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("CashRegisterClosings", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Cash register closings snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "cash_register_closings",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("cash_register_closings", snapshot, hasServerSnapshot)
                    val active = mutableListOf<CashRegisterClosing>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    val observedUpdatedAtMs = mutableListOf<Long>()
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val row = FirestoreDocMappers.docToCashRegisterClosing(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs, observedUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchCashDrawerMovementsInitialSeed(): Result<IncrementalDocBatch<CashDrawerMovement>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("cash_drawer_movements")
                .getQueryTracked(appContext, "cash_drawer_movements", Source.SERVER)
            val active = mutableListOf<CashDrawerMovement>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            val observedUpdatedAtMs = mutableListOf<Long>()
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > 0L) {
                    observedUpdatedAtMs.add(updatedAt)
                    if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                }
                val row = FirestoreDocMappers.docToCashDrawerMovement(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(
                IncrementalDocBatch(
                    active = active,
                    deletedIds = deletedIds,
                    maxUpdatedAtMs = maxUpdatedAtMs,
                    observedUpdatedAtMs = observedUpdatedAtMs
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamCashDrawerMovementsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<CashDrawerMovement>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "cash_drawer_movements", restartReason)
        val registration = firestore.collection("cash_drawer_movements")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("CashDrawerMovements", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Cash drawer movements snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "cash_drawer_movements",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("cash_drawer_movements", snapshot, hasServerSnapshot)
                    val active = mutableListOf<CashDrawerMovement>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    val observedUpdatedAtMs = mutableListOf<Long>()
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > 0L) {
                            observedUpdatedAtMs.add(updatedAt)
                            if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        }
                        val row = FirestoreDocMappers.docToCashDrawerMovement(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs, observedUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchRewardCouponsInitialSeed(): Result<IncrementalDocBatch<RewardCoupon>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("reward_coupons")
                .getQueryTracked(appContext, "reward_coupons", Source.SERVER)
            val active = mutableListOf<RewardCoupon>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToRewardCoupon(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamRewardCouponsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<RewardCoupon>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "reward_coupons", restartReason)
        val registration = firestore.collection("reward_coupons")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("RewardCoupons", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Reward coupons snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "reward_coupons",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("reward_coupons", snapshot, hasServerSnapshot)
                    val active = mutableListOf<RewardCoupon>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToRewardCoupon(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchLoyaltyTransactionsInitialSeed(): Result<IncrementalDocBatch<LoyaltyTransaction>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("loyalty_transactions")
                .getQueryTracked(appContext, "loyalty_transactions", Source.SERVER)
            val active = mutableListOf<LoyaltyTransaction>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToLoyaltyTransaction(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamLoyaltyTransactionsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<LoyaltyTransaction>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "loyalty_transactions", restartReason)
        val registration = firestore.collection("loyalty_transactions")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("LoyaltyTransactions", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Loyalty transactions snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "loyalty_transactions",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("loyalty_transactions", snapshot, hasServerSnapshot)
                    val active = mutableListOf<LoyaltyTransaction>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToLoyaltyTransaction(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun pushCashRegisterClosing(closing: CashRegisterClosing): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            firestore.collection("cash_register_closings").document(closing.id)
                .set(cashRegisterClosingToMap(closing), SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushCashDrawerMovement(mv: CashDrawerMovement): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            firestore.collection("cash_drawer_movements").document(mv.id)
                .set(cashDrawerMovementToMap(mv), SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    fun streamCashLedgerForShift(
        shiftId: String,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<List<CashLedgerEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val cleanShiftId = shiftId.trim()
        if (cleanShiftId.isBlank()) {
            close()
            return@callbackFlow
        }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "cash_ledger", restartReason)
        val registration = firestore.collection("cash_ledger")
            .whereEqualTo("shiftId", cleanShiftId)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("CashLedger", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Cash ledger snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "cash_ledger",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("cash_ledger", snapshot, hasServerSnapshot)
                    val entries = snapshot.documents.mapNotNull { FirestoreDocMappers.docToCashLedgerEntry(it) }
                    trySend(RemoteSnapshot(entries, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    fun streamMainCashBalances(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<CashBalancesEntity?>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "cash_balances", restartReason)
        val registration = firestore.collection("cash_balances")
            .document("main")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("CashBalances", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Cash balances snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "cash_balances",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val fromCache = snapshot.metadata.isFromCache
                    val isInitialServer = !fromCache && !hasServerSnapshot
                    FirestoreReadTelemetry.recordListenerSnapshot(
                        context = appContext,
                        listenerName = "cash_balances",
                        docCount = if (snapshot.exists()) 1 else 0,
                        changeCount = 1,
                        isInitialServerSnapshot = isInitialServer,
                        isFromCache = fromCache
                    )
                    if (!fromCache) hasServerSnapshot = true
                    trySend(RemoteSnapshot(FirestoreDocMappers.docToCashBalances(snapshot), fromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchCashLedgerForPocket(
        pocket: String,
        limit: Long = 100L
    ): Result<List<CashLedgerEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanPocket = pocket.trim().uppercase()
        return try {
            ensureNetworkEnabled()
            val snap = try {
                firestore.collection("cash_ledger")
                    .whereEqualTo("pocket", cleanPocket)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(limit)
                    .getQueryTracked(appContext, "cash_ledger")
            } catch (_: Exception) {
                firestore.collection("cash_ledger")
                    .whereEqualTo("pocket", cleanPocket)
                    .getQueryTracked(appContext, "cash_ledger")
            }
            val entries = snap.documents
                .mapNotNull { FirestoreDocMappers.docToCashLedgerEntry(it) }
                .sortedByDescending { it.createdAt }
                .take(limit.toInt())
            Result.success(entries)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchCashLedgerBySourceRef(sourceRef: String): Result<List<CashLedgerEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val cleanRef = sourceRef.trim()
        if (cleanRef.isBlank()) return Result.success(emptyList())
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("cash_ledger")
                .whereEqualTo("sourceRef", cleanRef)
                .getQueryTracked(appContext, "cash_ledger_ref")
            val entries = snap.documents.mapNotNull { FirestoreDocMappers.docToCashLedgerEntry(it) }
            Result.success(entries)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    /**
     * Atomically and idempotently commits [entries] (plus optional [closing] or [movement])
     * using a Firestore Transaction that reads existing `cash_ledger/{id}` and
     * `cash_balances/main` documents before applying the delta once.
     */
    suspend fun commitCashLedgerAndBalanceBatch(
        entries: List<CashLedgerEntry>,
        updatedByName: String,
        closing: CashRegisterClosing? = null,
        movement: CashDrawerMovement? = null,
        reserveOpeningSet: Boolean? = null,
        bankOpeningSet: Boolean? = null
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val deduped = entries.filter { it.id.isNotBlank() }.associateBy { it.id }.values.toList()
            val chunks = if (deduped.isEmpty()) listOf(emptyList()) else deduped.chunked(180)
            var latestBalances: CashBalancesEntity? = null

            chunks.forEachIndexed { index, chunk ->
                val resultBalances = firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, chunk)
                    if (index == 0) {
                        if (closing != null) {
                            tx.set(
                                firestore.collection("cash_register_closings").document(closing.id),
                                cashRegisterClosingToMap(closing),
                                SetOptions.merge()
                            )
                        }
                        if (movement != null) {
                            val mvRef = firestore.collection("cash_drawer_movements").document(movement.id)
                            if (movement.isDeleted) {
                                val nowMs = System.currentTimeMillis()
                                tx.set(
                                    mvRef,
                                    mapOf(
                                        "id" to movement.id,
                                        "isDeleted" to true,
                                        "deletedAt" to (movement.deletedAt.takeIf { it > 0L } ?: nowMs),
                                        "updatedAt" to nowMs
                                    ),
                                    SetOptions.merge()
                                )
                            } else {
                                tx.set(mvRef, cashDrawerMovementToMap(movement), SetOptions.merge())
                            }
                        }
                    }
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = chunk,
                        updatedByName = updatedByName,
                        reserveOpeningSet = if (index == 0) reserveOpeningSet else null,
                        bankOpeningSet = if (index == 0) bankOpeningSet else null
                    )
                }.await()
                if (resultBalances != null) {
                    latestBalances = resultBalances
                }
            }
            Result.success(latestBalances)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Cash transaction error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    /**
     * After all `cash_ledger` entries finish uploading to an empty `(default)` database,
     * ensures `cash_balances/main` preserves local opening flags and any historical pre-ledger
     * balance offset without double-counting already replayed ledger entries.
     */
    suspend fun reconcileCashBalancesForMigration(
        localBalances: CashBalancesEntity
    ): Result<CashBalancesEntity> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val reconciled = firestore.runTransaction { tx ->
                val ref = firestore.collection("cash_balances").document("main")
                val snap = tx.getDocumentTracked(appContext, ref, "cash_balances/main")
                val remote = if (snap.exists()) FirestoreDocMappers.docToCashBalances(snap) else null
                val targetReserve = com.example.util.BillDiscountCalculator.round2(localBalances.reserveBalance)
                val targetBank = com.example.util.BillDiscountCalculator.round2(localBalances.bankBalance)
                val targetResOpen = localBalances.reserveOpeningSet || (remote?.reserveOpeningSet == true)
                val targetBankOpen = localBalances.bankOpeningSet || (remote?.bankOpeningSet == true)
                val nowMs = System.currentTimeMillis()
                val needsWrite = remote == null ||
                    kotlin.math.abs(remote.reserveBalance - targetReserve) > 0.009 ||
                    kotlin.math.abs(remote.bankBalance - targetBank) > 0.009 ||
                    remote.reserveOpeningSet != targetResOpen ||
                    remote.bankOpeningSet != targetBankOpen
                if (needsWrite) {
                    val map = linkedMapOf<String, Any>(
                        "id" to "main",
                        "reserveBalance" to targetReserve,
                        "bankBalance" to targetBank,
                        "reserveOpeningSet" to targetResOpen,
                        "bankOpeningSet" to targetBankOpen,
                        "updatedAt" to maxOf(nowMs, localBalances.updatedAt)
                    )
                    if (localBalances.updatedByName.isNotBlank()) {
                        map["updatedByName"] = localBalances.updatedByName.take(200)
                    }
                    tx.set(ref, map, SetOptions.merge())
                }
                localBalances.copy(
                    id = "main",
                    reserveBalance = targetReserve,
                    bankBalance = targetBank,
                    reserveOpeningSet = targetResOpen,
                    bankOpeningSet = targetBankOpen,
                    needsSync = false
                )
            }.await()
            Result.success(reconciled)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushSupplierPaymentAndLedgerAtomically(
        ledgerEntry: LedgerEntry,
        updatedSupplier: Supplier,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String,
        onCashBalancesCommitted: ((CashBalancesEntity) -> Unit)? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            if (cashLedgerEntries.isEmpty()) {
                val batch = firestore.batch()
                batch.set(
                    firestore.collection("ledger_entries").document(ledgerEntry.id),
                    ledgerEntryToMap(ledgerEntry),
                    SetOptions.merge()
                )
                batch.set(
                    firestore.collection("suppliers").document(updatedSupplier.id),
                    supplierToMap(updatedSupplier),
                    SetOptions.merge()
                )
                batch.commit().await()
            } else {
                val committedBalances = firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                    tx.set(
                        firestore.collection("ledger_entries").document(ledgerEntry.id),
                        ledgerEntryToMap(ledgerEntry),
                        SetOptions.merge()
                    )
                    tx.set(
                        firestore.collection("suppliers").document(updatedSupplier.id),
                        supplierToMap(updatedSupplier),
                        SetOptions.merge()
                    )
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                }.await()
                committedBalances?.let { onCashBalancesCommitted?.invoke(it) }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Supplier payment batch error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "ledger_entries, suppliers, cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    data class ManualCreditGallaCommitResult(
        val customerBalance: Double,
        val cashBalances: CashBalancesEntity?,
        val oldCustomerBalance: Double? = null
    )

    /**
     * Single atomic Firestore transaction that:
     * (1) Adds/updates [ledgerEntry] in `ledger_entries`, `customers/{id}/public_ledger`, private
     *     `khata_accounts` mirrors (if linked), and updates customer's due balance idempotently, AND
     * (2) Adds/updates [movement] in `cash_drawer_movements` with identical ID & timestamp, plus
     *     any Cash Out [cashLedgerEntries] (for `UDHAR_GIVEN` cash loans only; empty for `CREDIT_GIVEN`).
     * Both writes execute in one Firestore `runTransaction` so both succeed or both fail.
     */
    suspend fun commitManualCustomerCreditFromGallaAtomically(
        targetCustomer: Customer,
        ledgerEntry: LedgerEntry,
        movement: CashDrawerMovement?,
        mirrorDetails: com.example.util.KhataMirrorDetails? = null,
        cashLedgerEntries: List<CashLedgerEntry> = emptyList(),
        updatedByName: String = "",
        oldLedgerEntryId: String = "",
        oldCustomerId: String = ""
    ): Result<ManualCreditGallaCommitResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val summaryUids = getLinkedUidsForCustomer(targetCustomer.id)
            val entryUids = if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(ledgerEntry)) {
                getLinkedUidsForCustomer(ledgerEntry.partyId)
            } else emptySet()
            val cleanOldLedgerId = oldLedgerEntryId.trim()
            val cleanOldCustomerId = oldCustomerId.trim()
            val oldEntryUids = if (cleanOldCustomerId.isNotBlank() && cleanOldCustomerId != targetCustomer.id) {
                getLinkedUidsForCustomer(cleanOldCustomerId)
            } else emptySet()

            val ledgerMap = ledgerEntryToMap(ledgerEntry)
            val publicMap = buildPublicLedgerEntryMap(ledgerEntry, mirrorDetails)
            val movementMap = movement?.takeIf { !it.isDeleted }?.let { cashDrawerMovementToMap(it) }

            val commitResult = firestore.runTransaction { tx ->
                // STEP 1: All Firestore reads BEFORE any writes
                val custRef = firestore.collection("customers").document(targetCustomer.id)
                val custSnap = tx.getDocumentTracked(appContext, custRef, "customers/${targetCustomer.id}")
                val serverCust = if (custSnap.exists()) {
                    FirestoreDocMappers.docToCustomer(custSnap) ?: targetCustomer
                } else {
                    targetCustomer
                }

                val ledgerRef = firestore.collection("ledger_entries").document(ledgerEntry.id)
                val ledgerSnap = tx.getDocumentTracked(appContext, ledgerRef, "ledger_entries/${ledgerEntry.id}")
                val existingLedger = if (ledgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(ledgerSnap) else null

                val mvRef = movement?.takeIf { it.id.isNotBlank() }?.let {
                    firestore.collection("cash_drawer_movements").document(it.id)
                }
                if (mvRef != null && movement != null) {
                    tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/${movement.id}")
                }

                var existingOldLedger: LedgerEntry? = null
                var serverOldCust: Customer? = null
                if (cleanOldLedgerId.isNotBlank() && cleanOldLedgerId != ledgerEntry.id) {
                    val oldLedgerRef = firestore.collection("ledger_entries").document(cleanOldLedgerId)
                    val oldLedgerSnap = tx.getDocumentTracked(appContext, oldLedgerRef, "ledger_entries/$cleanOldLedgerId")
                    existingOldLedger = if (oldLedgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(oldLedgerSnap) else null
                }
                if (cleanOldCustomerId.isNotBlank() && cleanOldCustomerId != targetCustomer.id) {
                    val oldCustRef = firestore.collection("customers").document(cleanOldCustomerId)
                    val oldCustSnap = tx.getDocumentTracked(appContext, oldCustRef, "customers/$cleanOldCustomerId")
                    serverOldCust = if (oldCustSnap.exists()) FirestoreDocMappers.docToCustomer(oldCustSnap) else null
                }

                val cashState = if (cashLedgerEntries.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                } else null

                // STEP 2: Compute idempotent balance delta inside transaction
                val targetDelta = if (
                    existingLedger != null &&
                    !existingLedger.isDeleted &&
                    existingLedger.partyId == targetCustomer.id
                ) {
                    val prevSign = if (com.example.utils.LedgerCalculator.customerEntryDelta(existingLedger) >= 0.0) 1.0 else -1.0
                    ledgerEntry.amount - (prevSign * existingLedger.amount)
                } else {
                    ledgerEntry.amount
                }
                val newTargetBal = com.example.utils.LedgerCalculator.roundMoney(serverCust.balance + targetDelta)
                val updatedTargetCust = serverCust.copy(balance = newTargetBal, needsSync = false)

                val prevLedgerForOldCust = when {
                    existingOldLedger != null && !existingOldLedger.isDeleted -> existingOldLedger
                    existingLedger != null && !existingLedger.isDeleted && existingLedger.partyId == cleanOldCustomerId && cleanOldCustomerId.isNotBlank() -> existingLedger
                    else -> null
                }
                var updatedOldCust: Customer? = null
                if (prevLedgerForOldCust != null && serverOldCust != null) {
                    val oldBal = com.example.utils.LedgerCalculator.roundMoney(serverOldCust.balance - prevLedgerForOldCust.amount)
                    updatedOldCust = serverOldCust.copy(balance = oldBal, needsSync = false)
                }

                // STEP 3: Write Customer Khata + Galla Movement + optional Cash Ledger atomically
                tx.set(custRef, customerToMap(updatedTargetCust), SetOptions.merge())
                if (summaryUids.isNotEmpty()) {
                    val summaryMap = buildPrivateKhataSummaryMap(updatedTargetCust)
                    for (uid in summaryUids) {
                        tx.set(firestore.collection("khata_accounts").document(uid), summaryMap, SetOptions.merge())
                    }
                }
                tx.set(ledgerRef, ledgerMap, SetOptions.merge())
                tx.set(
                    custRef.collection("public_ledger").document(ledgerEntry.id),
                    publicMap,
                    SetOptions.merge()
                )
                if (entryUids.isNotEmpty()) {
                    val (safeEntryId, entryMap) = buildPrivateKhataEntryPair(ledgerEntry, mirrorDetails)
                    for (uid in entryUids) {
                        tx.set(
                            firestore.collection("khata_accounts")
                                .document(uid)
                                .collection("entries")
                                .document(safeEntryId),
                            entryMap,
                            SetOptions.merge()
                        )
                    }
                }
                if (mvRef != null && movement != null) {
                    if (movement.isDeleted) {
                        val nowMs = System.currentTimeMillis()
                        tx.set(
                            mvRef,
                            mapOf(
                                "id" to movement.id,
                                "isDeleted" to true,
                                "deletedAt" to (movement.deletedAt.takeIf { it > 0L } ?: nowMs),
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    } else if (movementMap != null) {
                        tx.set(mvRef, movementMap, SetOptions.merge())
                    }
                }

                if (prevLedgerForOldCust != null) {
                    val nowMs = System.currentTimeMillis()
                    if (existingOldLedger != null && !existingOldLedger.isDeleted) {
                        tx.set(
                            firestore.collection("ledger_entries").document(existingOldLedger.id),
                            mapOf(
                                "id" to existingOldLedger.id,
                                "isDeleted" to true,
                                "deletedAt" to nowMs,
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    }
                    if (prevLedgerForOldCust.partyId.isNotBlank()) {
                        tx.delete(
                            firestore.collection("customers")
                                .document(prevLedgerForOldCust.partyId)
                                .collection("public_ledger")
                                .document(prevLedgerForOldCust.id)
                        )
                        val cleanSafeOldId = prevLedgerForOldCust.id.replace("/", "_")
                        for (uid in oldEntryUids) {
                            tx.delete(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(cleanSafeOldId)
                            )
                        }
                    }
                    if (updatedOldCust != null) {
                        tx.set(
                            firestore.collection("customers").document(updatedOldCust.id),
                            customerToMap(updatedOldCust),
                            SetOptions.merge()
                        )
                        if (oldEntryUids.isNotEmpty()) {
                            val oldSumMap = buildPrivateKhataSummaryMap(updatedOldCust)
                            for (uid in oldEntryUids) {
                                tx.set(firestore.collection("khata_accounts").document(uid), oldSumMap, SetOptions.merge())
                            }
                        }
                    }
                }

                val committedCashBalances = if (cashState != null && cashLedgerEntries.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                } else null

                ManualCreditGallaCommitResult(
                    customerBalance = updatedTargetCust.balance,
                    cashBalances = committedCashBalances,
                    oldCustomerBalance = updatedOldCust?.balance
                )
            }.await()

            Result.success(commitResult)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic Galla customer credit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "customers, ledger_entries, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a manual customer credit Galla movement together with its linked Khata
     * ledger entry, customer due balance reversal, and any cash ledger reversals in ONE transaction.
     */
    suspend fun deleteManualCreditFromGallaAtomically(
        movement: CashDrawerMovement?,
        ledgerEntry: LedgerEntry?,
        cashLedgerReversals: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<ManualCreditGallaCommitResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val custId = ledgerEntry?.partyId?.trim().orEmpty()
            val linkedUids = if (custId.isNotBlank()) getLinkedUidsForCustomer(custId) else emptySet()

            val result = firestore.runTransaction { tx ->
                val mvRef = movement?.takeIf { it.id.isNotBlank() }?.let {
                    firestore.collection("cash_drawer_movements").document(it.id)
                }
                if (mvRef != null && movement != null) {
                    tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/${movement.id}")
                }

                var existingLedger: LedgerEntry? = null
                var serverCust: Customer? = null
                if (ledgerEntry != null && ledgerEntry.id.isNotBlank()) {
                    val ledgerRef = firestore.collection("ledger_entries").document(ledgerEntry.id)
                    val ledgerSnap = tx.getDocumentTracked(appContext, ledgerRef, "ledger_entries/${ledgerEntry.id}")
                    existingLedger = if (ledgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(ledgerSnap) else null
                    if (custId.isNotBlank()) {
                        val custRef = firestore.collection("customers").document(custId)
                        val custSnap = tx.getDocumentTracked(appContext, custRef, "customers/$custId")
                        serverCust = if (custSnap.exists()) FirestoreDocMappers.docToCustomer(custSnap) else null
                    }
                }
                val cashState = if (cashLedgerReversals.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                } else null

                val nowMs = System.currentTimeMillis()
                if (mvRef != null && movement != null) {
                    tx.set(
                        mvRef,
                        mapOf(
                            "id" to movement.id,
                            "isDeleted" to true,
                            "deletedAt" to (movement.deletedAt.takeIf { it > 0L } ?: nowMs),
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                }

                var nextBalance = serverCust?.balance ?: 0.0
                if (ledgerEntry != null && ledgerEntry.id.isNotBlank()) {
                    tx.set(
                        firestore.collection("ledger_entries").document(ledgerEntry.id),
                        mapOf(
                            "id" to ledgerEntry.id,
                            "isDeleted" to true,
                            "deletedAt" to nowMs,
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                    if (custId.isNotBlank()) {
                        tx.delete(
                            firestore.collection("customers")
                                .document(custId)
                                .collection("public_ledger")
                                .document(ledgerEntry.id)
                        )
                        val safeEntryId = ledgerEntry.id.replace("/", "_")
                        for (uid in linkedUids) {
                            tx.delete(
                                firestore.collection("khata_accounts")
                                    .document(uid)
                                    .collection("entries")
                                    .document(safeEntryId)
                            )
                        }
                    }
                    if (serverCust != null && existingLedger != null && !existingLedger.isDeleted) {
                        nextBalance = com.example.utils.LedgerCalculator.roundMoney(
                            serverCust.balance - existingLedger.amount
                        )
                        val updatedCust = serverCust.copy(balance = nextBalance, needsSync = false)
                        tx.set(
                            firestore.collection("customers").document(updatedCust.id),
                            customerToMap(updatedCust),
                            SetOptions.merge()
                        )
                        if (linkedUids.isNotEmpty()) {
                            val sumMap = buildPrivateKhataSummaryMap(updatedCust)
                            for (uid in linkedUids) {
                                tx.set(firestore.collection("khata_accounts").document(uid), sumMap, SetOptions.merge())
                            }
                        }
                    }
                }

                val committedCashBalances = if (cashState != null && cashLedgerReversals.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                } else null

                ManualCreditGallaCommitResult(
                    customerBalance = nextBalance,
                    cashBalances = committedCashBalances
                )
            }.await()

            Result.success(result)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic delete Galla credit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "cash_drawer_movements, ledger_entries, customers, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    data class SupplierRefundCommitResult(
        val supplierBalance: Double,
        val cashBalances: CashBalancesEntity?,
        val oldSupplierBalance: Double? = null
    )

    /**
     * Single atomic Firestore transaction for Supplier Refund create/edit:
     * Updates `suppliers/{targetSupplier.id}` (and `suppliers/{oldSupplierId}` if reassigned),
     * `ledger_entries/{ledgerEntry.id}`, optional `cash_drawer_movements/{movement.id}`
     * (active for DRAWER, soft-deleted when switching to RESERVE/BANK), and
     * `cash_ledger` + `cash_balances/main` idempotently.
     */
    suspend fun commitSupplierRefundAtomically(
        targetSupplier: Supplier,
        ledgerEntry: LedgerEntry,
        movement: CashDrawerMovement?,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String,
        oldSupplierId: String = ""
    ): Result<SupplierRefundCommitResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val cleanOldSupplierId = oldSupplierId.trim()
            val ledgerMap = ledgerEntryToMap(ledgerEntry)
            val movementMap = movement?.takeIf { !it.isDeleted }?.let { cashDrawerMovementToMap(it) }

            val result = firestore.runTransaction { tx ->
                // STEP 1: All reads before any writes
                val supRef = firestore.collection("suppliers").document(targetSupplier.id)
                val supSnap = tx.getDocumentTracked(appContext, supRef, "suppliers/${targetSupplier.id}")
                val serverSup = if (supSnap.exists()) {
                    FirestoreDocMappers.docToSupplier(supSnap) ?: targetSupplier
                } else {
                    targetSupplier
                }

                val ledgerRef = firestore.collection("ledger_entries").document(ledgerEntry.id)
                val ledgerSnap = tx.getDocumentTracked(appContext, ledgerRef, "ledger_entries/${ledgerEntry.id}")
                val existingLedger = if (ledgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(ledgerSnap) else null

                val mvRef = movement?.takeIf { it.id.isNotBlank() }?.let {
                    firestore.collection("cash_drawer_movements").document(it.id)
                }
                if (mvRef != null && movement != null) {
                    tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/${movement.id}")
                }

                val resolvedOldSupId = cleanOldSupplierId.ifBlank {
                    existingLedger?.takeIf {
                        !it.isDeleted && it.partyId.isNotBlank() && it.partyId != targetSupplier.id
                    }?.partyId.orEmpty()
                }
                var serverOldSup: Supplier? = null
                if (resolvedOldSupId.isNotBlank() && resolvedOldSupId != targetSupplier.id) {
                    val oldSupRef = firestore.collection("suppliers").document(resolvedOldSupId)
                    val oldSupSnap = tx.getDocumentTracked(appContext, oldSupRef, "suppliers/$resolvedOldSupId")
                    serverOldSup = if (oldSupSnap.exists()) FirestoreDocMappers.docToSupplier(oldSupSnap) else null
                }

                val cashState = if (cashLedgerEntries.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                } else null

                // STEP 2: Compute idempotent supplier balance deltas
                val newDelta = com.example.utils.LedgerCalculator.supplierEntryDelta(ledgerEntry)
                val targetDelta = if (
                    existingLedger != null &&
                    !existingLedger.isDeleted &&
                    existingLedger.partyId == targetSupplier.id
                ) {
                    val oldDelta = com.example.utils.LedgerCalculator.supplierEntryDelta(existingLedger)
                    newDelta - oldDelta
                } else {
                    newDelta
                }
                val newTargetBal = com.example.utils.LedgerCalculator.roundMoney(serverSup.balance + targetDelta)
                val updatedTargetSup = serverSup.copy(balance = newTargetBal, needsSync = false)

                var updatedOldSup: Supplier? = null
                if (
                    serverOldSup != null &&
                    existingLedger != null &&
                    !existingLedger.isDeleted &&
                    existingLedger.partyId == serverOldSup.id
                ) {
                    val oldDelta = com.example.utils.LedgerCalculator.supplierEntryDelta(existingLedger)
                    val nextOldBal = com.example.utils.LedgerCalculator.roundMoney(serverOldSup.balance - oldDelta)
                    updatedOldSup = serverOldSup.copy(balance = nextOldBal, needsSync = false)
                }

                // STEP 3: Writes
                tx.set(supRef, supplierToMap(updatedTargetSup), SetOptions.merge())
                if (updatedOldSup != null) {
                    tx.set(
                        firestore.collection("suppliers").document(updatedOldSup.id),
                        supplierToMap(updatedOldSup),
                        SetOptions.merge()
                    )
                }
                tx.set(ledgerRef, ledgerMap, SetOptions.merge())

                if (mvRef != null && movement != null) {
                    if (movement.isDeleted) {
                        val nowMs = System.currentTimeMillis()
                        tx.set(
                            mvRef,
                            mapOf(
                                "id" to movement.id,
                                "isDeleted" to true,
                                "deletedAt" to (movement.deletedAt.takeIf { it > 0L } ?: nowMs),
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    } else if (movementMap != null) {
                        tx.set(mvRef, movementMap, SetOptions.merge())
                    }
                }

                val committedCashBalances = if (cashState != null && cashLedgerEntries.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                } else null

                SupplierRefundCommitResult(
                    supplierBalance = updatedTargetSup.balance,
                    cashBalances = committedCashBalances,
                    oldSupplierBalance = updatedOldSup?.balance
                )
            }.await()

            Result.success(result)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic supplier refund error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "suppliers, ledger_entries, cash_drawer_movements, cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a Supplier Refund together with supplier balance reversal,
     * soft-deleting `ledger_entries/{id}`, optional `cash_drawer_movements/{id}`, and
     * reversing `cash_ledger` + `cash_balances/main` in ONE Firestore transaction.
     */
    suspend fun deleteSupplierRefundAtomically(
        refundId: String,
        ledgerEntry: LedgerEntry?,
        movement: CashDrawerMovement?,
        cashLedgerReversals: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<SupplierRefundCommitResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val cleanId = refundId.trim()
            val resolvedSupId = ledgerEntry?.partyId?.trim().orEmpty()

            val result = firestore.runTransaction { tx ->
                val ledgerRef = firestore.collection("ledger_entries").document(cleanId)
                val ledgerSnap = tx.getDocumentTracked(appContext, ledgerRef, "ledger_entries/$cleanId")
                val existingLedger = if (ledgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(ledgerSnap) else null

                val supId = resolvedSupId.ifBlank { existingLedger?.partyId?.trim().orEmpty() }
                var serverSup: Supplier? = null
                if (supId.isNotBlank()) {
                    val supRef = firestore.collection("suppliers").document(supId)
                    val supSnap = tx.getDocumentTracked(appContext, supRef, "suppliers/$supId")
                    serverSup = if (supSnap.exists()) FirestoreDocMappers.docToSupplier(supSnap) else null
                }

                val mvId = movement?.id?.trim().orEmpty().ifBlank { cleanId }
                val mvRef = firestore.collection("cash_drawer_movements").document(mvId)
                val mvSnap = tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/$mvId")

                val cashState = if (cashLedgerReversals.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                } else null

                val nowMs = System.currentTimeMillis()
                tx.set(
                    ledgerRef,
                    mapOf(
                        "id" to cleanId,
                        "isDeleted" to true,
                        "deletedAt" to nowMs,
                        "updatedAt" to nowMs
                    ),
                    SetOptions.merge()
                )

                if (mvSnap.exists() || movement != null) {
                    tx.set(
                        mvRef,
                        mapOf(
                            "id" to mvId,
                            "isDeleted" to true,
                            "deletedAt" to nowMs,
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                }

                var nextSupBal = serverSup?.balance ?: 0.0
                if (serverSup != null && existingLedger != null && !existingLedger.isDeleted) {
                    val oldDelta = com.example.utils.LedgerCalculator.supplierEntryDelta(existingLedger)
                    nextSupBal = com.example.utils.LedgerCalculator.roundMoney(serverSup.balance - oldDelta)
                    val updatedSup = serverSup.copy(balance = nextSupBal, needsSync = false)
                    tx.set(
                        firestore.collection("suppliers").document(updatedSup.id),
                        supplierToMap(updatedSup),
                        SetOptions.merge()
                    )
                }

                val committedCashBalances = if (cashState != null && cashLedgerReversals.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                } else null

                SupplierRefundCommitResult(
                    supplierBalance = nextSupBal,
                    cashBalances = committedCashBalances
                )
            }.await()

            Result.success(result)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic delete supplier refund error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "ledger_entries, cash_drawer_movements, suppliers, cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    /**
     * Links an existing old `CashDrawerMovement` (type `SUPPLIER_REFUND`) to a Supplier by creating
     * the linked `SUPPLIER_REFUND` ledger entry and updating ONLY that supplier's balance.
     * Deliberately touches ZERO `cash_ledger` or `cash_balances/main` documents so money balances never change.
     */
    suspend fun linkOldGallaRefundToSupplierAtomically(
        targetSupplier: Supplier,
        movement: CashDrawerMovement,
        ledgerEntry: LedgerEntry
    ): Result<Double> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val ledgerMap = ledgerEntryToMap(ledgerEntry)
            val mvMap = cashDrawerMovementToMap(movement)

            val newBalance = firestore.runTransaction { tx ->
                val supRef = firestore.collection("suppliers").document(targetSupplier.id)
                val supSnap = tx.getDocumentTracked(appContext, supRef, "suppliers/${targetSupplier.id}")
                val serverSup = if (supSnap.exists()) {
                    FirestoreDocMappers.docToSupplier(supSnap) ?: targetSupplier
                } else {
                    targetSupplier
                }

                val ledgerRef = firestore.collection("ledger_entries").document(ledgerEntry.id)
                val ledgerSnap = tx.getDocumentTracked(appContext, ledgerRef, "ledger_entries/${ledgerEntry.id}")
                val existingLedger = if (ledgerSnap.exists()) FirestoreDocMappers.docToLedgerEntry(ledgerSnap) else null

                val mvRef = firestore.collection("cash_drawer_movements").document(movement.id)
                tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/${movement.id}")

                val newDelta = com.example.utils.LedgerCalculator.supplierEntryDelta(ledgerEntry)
                val targetDelta = if (
                    existingLedger != null &&
                    !existingLedger.isDeleted &&
                    existingLedger.partyId == targetSupplier.id
                ) {
                    newDelta - com.example.utils.LedgerCalculator.supplierEntryDelta(existingLedger)
                } else {
                    newDelta
                }
                val updatedBal = com.example.utils.LedgerCalculator.roundMoney(serverSup.balance + targetDelta)
                val updatedSup = serverSup.copy(balance = updatedBal, needsSync = false)

                tx.set(supRef, supplierToMap(updatedSup), SetOptions.merge())
                tx.set(ledgerRef, ledgerMap, SetOptions.merge())
                tx.set(mvRef, mvMap, SetOptions.merge())
                updatedBal
            }.await()

            Result.success(newBalance)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic link old Galla refund error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "suppliers, ledger_entries, cash_drawer_movements",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    data class SupplierRefundRepairCommitResult(
        val updatedSupplierBalances: Map<String, Double>,
        val cashBalances: CashBalancesEntity?
    )

    /**
     * Atomically applies user-confirmed repairs to saved supplier refunds (fixing ledger entry type/cashSource,
     * recalculating affected supplier balances, and optionally creating missing Drawer movements or Reserve/Bank
     * `cash_ledger` legs) in ONE Firestore transaction.
     */
    suspend fun applySupplierRefundRepairsAtomically(
        targetBalancesBySupplierId: Map<String, Double>,
        fallbackSuppliersById: Map<String, Supplier>,
        ledgerEntriesToUpdate: List<LedgerEntry>,
        movementsToUpsert: List<CashDrawerMovement>,
        cashLedgerEntriesToWrite: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<SupplierRefundRepairCommitResult> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val supplierIds = targetBalancesBySupplierId.keys.filter { it.isNotBlank() }.distinct()
            val ledgerMaps = ledgerEntriesToUpdate.associate { it.id to ledgerEntryToMap(it) }
            val mvMaps = movementsToUpsert.associate { it.id to cashDrawerMovementToMap(it) }

            val result = firestore.runTransaction { tx ->
                // STEP 1: All reads before any writes
                val serverSuppliers = linkedMapOf<String, Supplier>()
                for (supId in supplierIds) {
                    val supRef = firestore.collection("suppliers").document(supId)
                    val supSnap = tx.getDocumentTracked(appContext, supRef, "suppliers/$supId")
                    val base = if (supSnap.exists()) {
                        FirestoreDocMappers.docToSupplier(supSnap)
                    } else null
                    val resolved = base ?: fallbackSuppliersById[supId]
                    if (resolved != null) {
                        serverSuppliers[supId] = resolved
                    }
                }
                for (entry in ledgerEntriesToUpdate) {
                    val ledRef = firestore.collection("ledger_entries").document(entry.id)
                    tx.getDocumentTracked(appContext, ledRef, "ledger_entries/${entry.id}")
                }
                for (mv in movementsToUpsert) {
                    val mvRef = firestore.collection("cash_drawer_movements").document(mv.id)
                    tx.getDocumentTracked(appContext, mvRef, "cash_drawer_movements/${mv.id}")
                }
                val cashState = if (cashLedgerEntriesToWrite.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerEntriesToWrite)
                } else null

                // STEP 2 & 3: Writes
                val nextBalances = linkedMapOf<String, Double>()
                for ((supId, serverSup) in serverSuppliers) {
                    val targetBal = com.example.utils.LedgerCalculator.roundMoney(
                        targetBalancesBySupplierId[supId] ?: serverSup.balance
                    )
                    nextBalances[supId] = targetBal
                    val updatedSup = serverSup.copy(balance = targetBal, needsSync = false)
                    tx.set(
                        firestore.collection("suppliers").document(supId),
                        supplierToMap(updatedSup),
                        SetOptions.merge()
                    )
                }
                for (entry in ledgerEntriesToUpdate) {
                    val map = ledgerMaps[entry.id] ?: continue
                    tx.set(
                        firestore.collection("ledger_entries").document(entry.id),
                        map,
                        SetOptions.merge()
                    )
                }
                for (mv in movementsToUpsert) {
                    val map = mvMaps[mv.id] ?: continue
                    tx.set(
                        firestore.collection("cash_drawer_movements").document(mv.id),
                        map,
                        SetOptions.merge()
                    )
                }
                val committedCashBal = if (cashState != null && cashLedgerEntriesToWrite.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntriesToWrite,
                        updatedByName = updatedByName
                    )
                } else null

                SupplierRefundRepairCommitResult(
                    updatedSupplierBalances = nextBalances,
                    cashBalances = committedCashBal
                )
            }.await()

            Result.success(result)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Atomic supplier refund repair error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "suppliers, ledger_entries, cash_drawer_movements, cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    /**
     * Atomically and idempotently inserts missing [CashDrawerMovement] records (and optional
     * [CashLedgerEntry] rows for Cash Given items) for reconciled customer credits.
     * Existing movement IDs are preserved without duplication.
     */
    suspend fun commitReconcileMissingGallaCreditsAtomically(
        movements: List<CashDrawerMovement>,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        if (movements.isEmpty()) return Result.success(null)
        return try {
            ensureNetworkEnabled()
            val ledgerBySourceRef = cashLedgerEntries.groupBy { it.sourceRef }
            var latestBalances: CashBalancesEntity? = null
            for (mvChunk in movements.chunked(120)) {
                val chunkLedger = mvChunk.flatMap { ledgerBySourceRef[it.id].orEmpty() }
                val balancesRes = firestore.runTransaction { tx ->
                    val existingMvById = LinkedHashMap<String, Boolean>(mvChunk.size)
                    for (mv in mvChunk) {
                        val snap = tx.getDocumentTracked(
                            appContext,
                            firestore.collection("cash_drawer_movements").document(mv.id),
                            "cash_drawer_movements/${mv.id}"
                        )
                        existingMvById[mv.id] = snap.exists()
                    }
                    val cashState = if (chunkLedger.isNotEmpty()) {
                        readCashLedgerTxState(firestore, tx, chunkLedger)
                    } else null

                    for (mv in mvChunk) {
                        if (existingMvById[mv.id] != true) {
                            tx.set(
                                firestore.collection("cash_drawer_movements").document(mv.id),
                                cashDrawerMovementToMap(mv),
                                SetOptions.merge()
                            )
                        }
                    }
                    if (cashState != null && chunkLedger.isNotEmpty()) {
                        writeCashLedgerTxState(
                            firestore = firestore,
                            tx = tx,
                            prepared = cashState,
                            incomingEntries = chunkLedger,
                            updatedByName = updatedByName
                        )
                    } else null
                }.await()
                if (balancesRes != null) {
                    latestBalances = balancesRes
                }
            }
            Result.success(latestBalances)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Reconcile Galla credits error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "cash_drawer_movements, cash_ledger, cash_balances",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun fetchAllCashLedgerEntriesServer(): Result<List<CashLedgerEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = withTimeout(15_000L) {
                firestore.collection("cash_ledger")
                    .getQueryTracked(appContext, "cash_ledger_recalc", Source.SERVER)
            }
            val entries = snap.documents.mapNotNull { FirestoreDocMappers.docToCashLedgerEntry(it) }
            Result.success(entries)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun fetchMainCashBalancesServer(): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = withTimeout(10_000L) {
                firestore.collection("cash_balances").document("main")
                    .getDocumentTracked(appContext, "cash_balances_recalc", Source.SERVER)
            }
            val entity = if (snap.exists()) FirestoreDocMappers.docToCashBalances(snap) else null
            Result.success(entity)
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    suspend fun overwriteMainCashBalancesFromRecalculation(
        reserveBalance: Double,
        bankBalance: Double,
        reserveOpeningSet: Boolean,
        bankOpeningSet: Boolean,
        updatedByName: String
    ): Result<CashBalancesEntity> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val nowMs = System.currentTimeMillis()
            val safeReserve = com.example.util.BillDiscountCalculator.round2(reserveBalance)
            val safeBank = com.example.util.BillDiscountCalculator.round2(bankBalance)
            val saved = firestore.runTransaction { tx ->
                val balRef = firestore.collection("cash_balances").document("main")
                val snap = tx.getDocumentTracked(appContext, balRef, "cash_balances/main")
                val existing = if (snap.exists()) FirestoreDocMappers.docToCashBalances(snap) else null
                val finalReserveOpen = reserveOpeningSet || (existing?.reserveOpeningSet == true)
                val finalBankOpen = bankOpeningSet || (existing?.bankOpeningSet == true)
                val balMap = linkedMapOf<String, Any>(
                    "id" to "main",
                    "reserveBalance" to safeReserve,
                    "bankBalance" to safeBank,
                    "reserveOpeningSet" to finalReserveOpen,
                    "bankOpeningSet" to finalBankOpen,
                    "updatedAt" to nowMs
                )
                if (updatedByName.isNotBlank()) {
                    balMap["updatedByName"] = updatedByName.take(200)
                }
                tx.set(balRef, balMap, SetOptions.merge())
                CashBalancesEntity(
                    id = "main",
                    reserveBalance = safeReserve,
                    bankBalance = safeBank,
                    reserveOpeningSet = finalReserveOpen,
                    bankOpeningSet = finalBankOpen,
                    updatedAt = nowMs,
                    updatedByName = updatedByName,
                    needsSync = false
                )
            }.await()
            Result.success(saved)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Recalculate balances error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun pushRewardCoupon(coupon: RewardCoupon): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            firestore.collection("reward_coupons").document(coupon.id)
                .set(rewardCouponToMap(coupon), SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushLoyaltyAdjustmentAtomically(
        updatedCustomer: Customer,
        tx: LoyaltyTransaction
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("customers").document(updatedCustomer.id),
                customerToMap(updatedCustomer),
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("loyalty_transactions").document(tx.id),
                loyaltyTransactionToMap(tx),
                SetOptions.merge()
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Shop 2 Stock Transfers, Payments & Shortages
    // -------------------------------------------------------------------------

    private fun stockTransferToMap(transfer: StockTransfer): Map<String, Any?> {
        val lineMaps = StockTransferEngine.itemsFromJson(transfer.itemsJson).map { line ->
            linkedMapOf<String, Any?>(
                "lineId" to line.lineId,
                "productId" to line.productId,
                "productName" to line.productName.take(200),
                "unitType" to line.unitType.take(40),
                "baseUnitType" to line.effectiveBaseUnitType().take(40),
                "unitMultiplier" to line.effectiveUnitMultiplier(),
                "sentQty" to line.sentQty,
                "receivedQty" to line.receivedQty,
                "shortQty" to line.shortQty,
                "baseSentQty" to line.effectiveBaseSentQty(),
                "baseReceivedQty" to line.effectiveBaseReceivedQty(),
                "baseShortQty" to line.effectiveBaseShortQty(),
                "unitPrice" to line.unitPrice,
                "sentTotal" to line.sentTotal,
                "receivedTotal" to line.receivedTotal,
                "shortTotal" to line.shortTotal
            )
        }
        return linkedMapOf(
            "id" to transfer.id,
            "transferNumber" to transfer.transferNumber.take(80),
            "status" to transfer.status,
            "items" to lineMaps,
            "sentTotalAmount" to transfer.sentTotalAmount,
            "receivedTotalAmount" to transfer.receivedTotalAmount,
            "shortTotalAmount" to transfer.shortTotalAmount,
            "advanceAppliedAmount" to transfer.advanceAppliedAmount,
            "paidCashAmount" to transfer.paidCashAmount,
            "paidUpiAmount" to transfer.paidUpiAmount,
            "creditDueAmount" to transfer.creditDueAmount,
            "paymentChoice" to transfer.paymentChoice.take(40),
            "note" to transfer.note.take(1000),
            "staffId" to transfer.staffId.take(160),
            "staffName" to transfer.staffName.take(200),
            "createdAt" to transfer.createdAt,
            "receivedAt" to transfer.receivedAt,
            "cancelledAt" to transfer.cancelledAt,
            "cancelReason" to transfer.cancelReason.take(500),
            "isDeleted" to transfer.isDeleted,
            "deletedAt" to transfer.deletedAt,
            "updatedAt" to System.currentTimeMillis()
        )
    }

    private fun shop2PaymentToMap(payment: Shop2Payment): Map<String, Any?> = linkedMapOf(
        "id" to payment.id,
        "amount" to payment.amount,
        "paymentMode" to payment.paymentMode,
        "paymentKind" to payment.paymentKind,
        "transferId" to payment.transferId.take(160),
        "transferNumber" to payment.transferNumber.take(80),
        "gallaMovementId" to payment.gallaMovementId.take(160),
        "cashLedgerId" to payment.cashLedgerId.take(160),
        "shiftId" to payment.shiftId.take(160),
        "note" to payment.note.take(1000),
        "staffId" to payment.staffId.take(160),
        "staffName" to payment.staffName.take(200),
        "datetime" to payment.datetime,
        "isReversed" to payment.isReversed,
        "reversedAt" to payment.reversedAt,
        "reverseReason" to payment.reverseReason.take(500),
        "reversedByName" to payment.reversedByName.take(200),
        "isDeleted" to payment.isDeleted,
        "deletedAt" to payment.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun shop2ShortageToMap(shortage: Shop2ShortageItem): Map<String, Any?> = linkedMapOf(
        "id" to shortage.id,
        "transferId" to shortage.transferId.take(160),
        "transferNumber" to shortage.transferNumber.take(80),
        "productId" to shortage.productId.take(160),
        "productName" to shortage.productName.take(200),
        "unitType" to shortage.unitType.take(40),
        "sentQty" to shortage.sentQty,
        "receivedQty" to shortage.receivedQty,
        "shortQty" to shortage.shortQty,
        "unitPrice" to shortage.unitPrice,
        "lossAmount" to shortage.lossAmount,
        "resolutionStatus" to shortage.resolutionStatus,
        "resolutionNote" to shortage.resolutionNote.take(1000),
        "linkedStockOutId" to shortage.linkedStockOutId.take(160),
        "resolvedAt" to shortage.resolvedAt,
        "resolvedByName" to shortage.resolvedByName.take(200),
        "createdAt" to shortage.createdAt,
        "isDeleted" to shortage.isDeleted,
        "deletedAt" to shortage.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    private fun shop2ChargeToMap(charge: Shop2Charge): Map<String, Any?> = linkedMapOf(
        "id" to charge.id,
        "amount" to charge.amount,
        "entryKind" to charge.entryKind,
        "sourcePocket" to charge.sourcePocket,
        "gallaMovementId" to charge.gallaMovementId.take(160),
        "cashLedgerId" to charge.cashLedgerId.take(160),
        "shiftId" to charge.shiftId.take(160),
        "note" to charge.note.take(1000),
        "staffId" to charge.staffId.take(160),
        "staffName" to charge.staffName.take(200),
        "datetime" to charge.datetime,
        "isReversed" to charge.isReversed,
        "reversedAt" to charge.reversedAt,
        "reverseReason" to charge.reverseReason.take(500),
        "reversedByName" to charge.reversedByName.take(200),
        "isDeleted" to charge.isDeleted,
        "deletedAt" to charge.deletedAt,
        "updatedAt" to System.currentTimeMillis()
    )

    suspend fun fetchStockTransfersInitialSeed(): Result<IncrementalDocBatch<StockTransfer>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("stock_transfers")
                .getQueryTracked(appContext, "stock_transfers", Source.SERVER)
            val active = mutableListOf<StockTransfer>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToStockTransfer(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamStockTransfersIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<StockTransfer>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "stock_transfers", restartReason)
        val registration = firestore.collection("stock_transfers")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("StockTransfers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Stock transfers snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "stock_transfers",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("stock_transfers", snapshot, hasServerSnapshot)
                    val active = mutableListOf<StockTransfer>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToStockTransfer(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchShop2PaymentsInitialSeed(): Result<IncrementalDocBatch<Shop2Payment>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("shop2_payments")
                .getQueryTracked(appContext, "shop2_payments", Source.SERVER)
            val active = mutableListOf<Shop2Payment>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToShop2Payment(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamShop2PaymentsIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Shop2Payment>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "shop2_payments", restartReason)
        val registration = firestore.collection("shop2_payments")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Shop2Payments", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Shop 2 payments snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "shop2_payments",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("shop2_payments", snapshot, hasServerSnapshot)
                    val active = mutableListOf<Shop2Payment>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToShop2Payment(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchShop2ShortagesInitialSeed(): Result<IncrementalDocBatch<Shop2ShortageItem>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("shop2_shortages")
                .getQueryTracked(appContext, "shop2_shortages", Source.SERVER)
            val active = mutableListOf<Shop2ShortageItem>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToShop2ShortageItem(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamShop2ShortagesIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Shop2ShortageItem>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "shop2_shortages", restartReason)
        val registration = firestore.collection("shop2_shortages")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Shop2Shortages", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Shop 2 shortages snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "shop2_shortages",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("shop2_shortages", snapshot, hasServerSnapshot)
                    val active = mutableListOf<Shop2ShortageItem>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToShop2ShortageItem(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun commitStockTransferSendOrCancelAtomically(
        transfer: StockTransfer,
        updatedProducts: List<Product>,
        updatedBatches: List<ProductBatch>,
        catalogMirrorProducts: List<Product>
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("stock_transfers").document(transfer.id),
                stockTransferToMap(transfer),
                SetOptions.merge()
            )
            for (product in updatedProducts) {
                batch.set(
                    firestore.collection("products").document(product.id),
                    productToMap(product),
                    SetOptions.merge()
                )
            }
            if (catalogMirrorProducts.isNotEmpty()) {
                val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                for (catalogProd in catalogMirrorProducts) {
                    if (catalogProd.id.isNotBlank()) {
                        batch.set(
                            catalogCol.document(catalogProd.id),
                            com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                                product = catalogProd,
                                updatedAtValue = FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }
            for (b in updatedBatches) {
                if (b.id.isNotBlank()) {
                    batch.set(
                        firestore.collection("product_batches").document(b.id),
                        batchToMap(b),
                        SetOptions.merge()
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Stock transfer stock commit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "stock_transfers, products, product_batches",
                operation = "batch_commit"
            )
            Result.failure(e)
        }
    }

    suspend fun commitStockTransferReceiveAtomically(
        transfer: StockTransfer,
        shortages: List<Shop2ShortageItem>,
        payment: Shop2Payment?,
        gallaMovement: CashDrawerMovement?,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            if (cashLedgerEntries.isEmpty()) {
                val batch = firestore.batch()
                batch.set(
                    firestore.collection("stock_transfers").document(transfer.id),
                    stockTransferToMap(transfer),
                    SetOptions.merge()
                )
                for (sh in shortages) {
                    batch.set(
                        firestore.collection("shop2_shortages").document(sh.id),
                        shop2ShortageToMap(sh),
                        SetOptions.merge()
                    )
                }
                if (payment != null) {
                    batch.set(
                        firestore.collection("shop2_payments").document(payment.id),
                        shop2PaymentToMap(payment),
                        SetOptions.merge()
                    )
                }
                if (gallaMovement != null) {
                    batch.set(
                        firestore.collection("cash_drawer_movements").document(gallaMovement.id),
                        cashDrawerMovementToMap(gallaMovement),
                        SetOptions.merge()
                    )
                }
                batch.commit().await()
                Result.success(null)
            } else {
                val committedBalances = firestore.runTransaction { tx ->
                    val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                    tx.set(
                        firestore.collection("stock_transfers").document(transfer.id),
                        stockTransferToMap(transfer),
                        SetOptions.merge()
                    )
                    for (sh in shortages) {
                        tx.set(
                            firestore.collection("shop2_shortages").document(sh.id),
                            shop2ShortageToMap(sh),
                            SetOptions.merge()
                        )
                    }
                    if (payment != null) {
                        tx.set(
                            firestore.collection("shop2_payments").document(payment.id),
                            shop2PaymentToMap(payment),
                            SetOptions.merge()
                        )
                    }
                    if (gallaMovement != null) {
                        tx.set(
                            firestore.collection("cash_drawer_movements").document(gallaMovement.id),
                            cashDrawerMovementToMap(gallaMovement),
                            SetOptions.merge()
                        )
                    }
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerEntries,
                        updatedByName = updatedByName
                    )
                }.await()
                Result.success(committedBalances)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 receive commit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "stock_transfers, shop2_shortages, shop2_payments, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun commitShop2PaymentAtomically(
        payment: Shop2Payment,
        gallaMovement: CashDrawerMovement?,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val committedBalances = firestore.runTransaction { tx ->
                val cashState = readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                tx.set(
                    firestore.collection("shop2_payments").document(payment.id),
                    shop2PaymentToMap(payment),
                    SetOptions.merge()
                )
                if (gallaMovement != null) {
                    tx.set(
                        firestore.collection("cash_drawer_movements").document(gallaMovement.id),
                        cashDrawerMovementToMap(gallaMovement),
                        SetOptions.merge()
                    )
                }
                writeCashLedgerTxState(
                    firestore = firestore,
                    tx = tx,
                    prepared = cashState,
                    incomingEntries = cashLedgerEntries,
                    updatedByName = updatedByName
                )
            }.await()
            Result.success(committedBalances)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 payment commit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "shop2_payments, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun reverseShop2PaymentAtomically(
        reversedPayment: Shop2Payment,
        deletedMovement: CashDrawerMovement?,
        cashLedgerReversals: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val nowMs = System.currentTimeMillis()
            val committedBalances = firestore.runTransaction { tx ->
                val cashState = if (cashLedgerReversals.isNotEmpty()) {
                    readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                } else null
                tx.set(
                    firestore.collection("shop2_payments").document(reversedPayment.id),
                    shop2PaymentToMap(reversedPayment),
                    SetOptions.merge()
                )
                if (deletedMovement != null && deletedMovement.id.isNotBlank()) {
                    tx.set(
                        firestore.collection("cash_drawer_movements").document(deletedMovement.id),
                        mapOf(
                            "id" to deletedMovement.id,
                            "isDeleted" to true,
                            "deletedAt" to (deletedMovement.deletedAt.takeIf { it > 0L } ?: nowMs),
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    )
                }
                if (cashState != null && cashLedgerReversals.isNotEmpty()) {
                    writeCashLedgerTxState(
                        firestore = firestore,
                        tx = tx,
                        prepared = cashState,
                        incomingEntries = cashLedgerReversals,
                        updatedByName = updatedByName
                    )
                } else null
            }.await()
            Result.success(committedBalances)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 payment reverse error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "shop2_payments, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun fetchShop2ChargesInitialSeed(): Result<IncrementalDocBatch<Shop2Charge>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val snap = firestore.collection("shop2_charges")
                .getQueryTracked(appContext, "shop2_charges", Source.SERVER)
            val active = mutableListOf<Shop2Charge>()
            val deletedIds = linkedSetOf<String>()
            var maxUpdatedAtMs = 0L
            for (doc in snap.documents) {
                val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                val row = FirestoreDocMappers.docToShop2Charge(doc) ?: continue
                if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
            }
            Result.success(IncrementalDocBatch(active = active, deletedIds = deletedIds, maxUpdatedAtMs = maxUpdatedAtMs))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            Result.failure(e)
        }
    }

    fun streamShop2ChargesIncremental(
        afterUpdatedAtMs: Long,
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<RemoteSnapshot<IncrementalDocBatch<Shop2Charge>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        var hasServerSnapshot = false
        FirestoreReadTelemetry.recordListenerRestart(appContext, "shop2_charges", restartReason)
        val registration = firestore.collection("shop2_charges")
            .whereGreaterThan("updatedAt", afterUpdatedAtMs)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Shop2Charges", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError(
                        errorMsg = error.message ?: "Shop 2 charges snapshot error",
                        details = error.stackTraceToString(),
                        error = error,
                        collectionName = "shop2_charges",
                        operation = "snapshot_listener"
                    )
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasServerSnapshot = recordStreamSnapshot("shop2_charges", snapshot, hasServerSnapshot)
                    val active = mutableListOf<Shop2Charge>()
                    val deletedIds = linkedSetOf<String>()
                    var maxUpdatedAtMs = 0L
                    for (doc in snapshot.documents) {
                        val updatedAt = FirestoreDocMappers.extractUpdatedAtMillis(doc)
                        if (updatedAt > maxUpdatedAtMs) maxUpdatedAtMs = updatedAt
                        val row = FirestoreDocMappers.docToShop2Charge(doc) ?: continue
                        if (row.isDeleted) deletedIds.add(row.id) else active.add(row)
                    }
                    trySend(
                        RemoteSnapshot(
                            IncrementalDocBatch(active, deletedIds, maxUpdatedAtMs),
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun commitShop2ChargeAtomically(
        charge: Shop2Charge,
        gallaMovement: CashDrawerMovement?,
        cashLedgerEntries: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            if (cashLedgerEntries.isEmpty() && gallaMovement == null) {
                firestore.collection("shop2_charges").document(charge.id)
                    .set(shop2ChargeToMap(charge), SetOptions.merge())
                    .await()
                Result.success(null)
            } else {
                val committedBalances = firestore.runTransaction { tx ->
                    val cashState = if (cashLedgerEntries.isNotEmpty()) {
                        readCashLedgerTxState(firestore, tx, cashLedgerEntries)
                    } else null
                    tx.set(
                        firestore.collection("shop2_charges").document(charge.id),
                        shop2ChargeToMap(charge),
                        SetOptions.merge()
                    )
                    if (gallaMovement != null) {
                        tx.set(
                            firestore.collection("cash_drawer_movements").document(gallaMovement.id),
                            cashDrawerMovementToMap(gallaMovement),
                            SetOptions.merge()
                        )
                    }
                    if (cashState != null && cashLedgerEntries.isNotEmpty()) {
                        writeCashLedgerTxState(
                            firestore = firestore,
                            tx = tx,
                            prepared = cashState,
                            incomingEntries = cashLedgerEntries,
                            updatedByName = updatedByName
                        )
                    } else null
                }.await()
                Result.success(committedBalances)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 charge commit error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "shop2_charges, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun reverseShop2ChargeAtomically(
        reversedCharge: Shop2Charge,
        deletedMovement: CashDrawerMovement?,
        cashLedgerReversals: List<CashLedgerEntry>,
        updatedByName: String
    ): Result<CashBalancesEntity?> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val nowMs = System.currentTimeMillis()
            if (deletedMovement == null && cashLedgerReversals.isEmpty()) {
                firestore.collection("shop2_charges").document(reversedCharge.id)
                    .set(shop2ChargeToMap(reversedCharge), SetOptions.merge())
                    .await()
                Result.success(null)
            } else {
                val committedBalances = firestore.runTransaction { tx ->
                    val cashState = if (cashLedgerReversals.isNotEmpty()) {
                        readCashLedgerTxState(firestore, tx, cashLedgerReversals)
                    } else null
                    tx.set(
                        firestore.collection("shop2_charges").document(reversedCharge.id),
                        shop2ChargeToMap(reversedCharge),
                        SetOptions.merge()
                    )
                    if (deletedMovement != null && deletedMovement.id.isNotBlank()) {
                        tx.set(
                            firestore.collection("cash_drawer_movements").document(deletedMovement.id),
                            mapOf(
                                "id" to deletedMovement.id,
                                "isDeleted" to true,
                                "deletedAt" to (deletedMovement.deletedAt.takeIf { it > 0L } ?: nowMs),
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    }
                    if (cashState != null && cashLedgerReversals.isNotEmpty()) {
                        writeCashLedgerTxState(
                            firestore = firestore,
                            tx = tx,
                            prepared = cashState,
                            incomingEntries = cashLedgerReversals,
                            updatedByName = updatedByName
                        )
                    } else null
                }.await()
                Result.success(committedBalances)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 charge reverse error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "shop2_charges, cash_drawer_movements, cash_ledger",
                operation = "transaction"
            )
            Result.failure(e)
        }
    }

    suspend fun resolveShop2ShortageAtomically(
        shortage: Shop2ShortageItem,
        restoredProduct: Product?,
        restoredBatches: List<ProductBatch>,
        stockOutEntry: StockOutEntry?,
        linkedExpense: Expense?,
        mirrorCatalog: Boolean
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore not initialized"))
        return try {
            ensureNetworkEnabled()
            val batch = firestore.batch()
            batch.set(
                firestore.collection("shop2_shortages").document(shortage.id),
                shop2ShortageToMap(shortage),
                SetOptions.merge()
            )
            if (restoredProduct != null) {
                batch.set(
                    firestore.collection("products").document(restoredProduct.id),
                    productToMap(restoredProduct),
                    SetOptions.merge()
                )
                if (mirrorCatalog && restoredProduct.id.isNotBlank()) {
                    batch.set(
                        firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
                            .document(restoredProduct.id),
                        com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                            product = restoredProduct,
                            updatedAtValue = FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            for (b in restoredBatches) {
                if (b.id.isNotBlank()) {
                    batch.set(
                        firestore.collection("product_batches").document(b.id),
                        batchToMap(b),
                        SetOptions.merge()
                    )
                }
            }
            if (stockOutEntry != null) {
                batch.set(
                    firestore.collection("stock_out_entries").document(stockOutEntry.id),
                    stockOutToMap(stockOutEntry),
                    SetOptions.merge()
                )
            }
            if (linkedExpense != null) {
                batch.set(
                    firestore.collection("expenses").document(linkedExpense.id),
                    expenseToMap(linkedExpense),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError(
                errorMsg = e.message ?: "Shop 2 shortage resolve error",
                details = e.stackTraceToString(),
                error = e,
                collectionName = "shop2_shortages, products, product_batches, stock_out_entries, expenses",
                operation = "batch_commit"
            )
            Result.failure(e)
        }
    }

    suspend fun softDeleteFirestoreDoc(collectionName: String, docId: String, deletedAtMs: Long): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val now = System.currentTimeMillis()
            val resolvedDeletedAt = if (deletedAtMs > 0L) deletedAtMs else now
            firestore.collection(collectionName).document(docId)
                .set(
                    mapOf(
                        "id" to docId,
                        "isDeleted" to true,
                        "deletedAt" to resolvedDeletedAt,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Performs exactly 1 write and 1 server read on `migration_status/default_db_write_read_probe`
     * in the connected Firestore database (`(default)`) to verify whether `(default)` allows
     * writes and reads without billing errors before any bulk marking or upload begins.
     */
    suspend fun testDefaultDbWriteAndReadProbe(
        deviceName: String,
        isTablet: Boolean
    ): DefaultDbPreflightResult {
        val dbId = getConnectedDatabaseId()
        val nowMs = System.currentTimeMillis()
        val firestore = db ?: return DefaultDbPreflightResult(
            passed = false,
            isBillingRequired = false,
            databaseId = dbId,
            errorCode = "UNAVAILABLE",
            rawMessage = "Sign in as authorized staff before testing (default) Firestore.",
            testedAtMs = nowMs
        )
        return try {
            ensureNetworkEnabled()
            val probeDoc = firestore
                .collection("migration_status")
                .document("default_db_write_read_probe")
            val payload = mapOf(
                "probeId" to "default_db_write_read_probe",
                "databaseId" to dbId,
                "testedAtMs" to nowMs,
                "deviceName" to deviceName.take(120),
                "deviceRole" to if (isTablet) "TABLET" else "PHONE",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            // 1 write
            withTimeout(15_000L) {
                probeDoc.set(payload, SetOptions.merge()).await()
            }
            QuotaCircuitBreaker.recordBackgroundWrites(appContext, 1)

            // 1 server read
            val snap = withTimeout(15_000L) {
                probeDoc.getDocumentTracked(
                    context = appContext,
                    targetLabel = "migration_status/default_db_write_read_probe",
                    source = Source.SERVER
                )
            }
            val confirmedTs = snap.getLong("testedAtMs") ?: 0L
            if (!snap.exists() || confirmedTs != nowMs) {
                DefaultDbPreflightResult(
                    passed = false,
                    isBillingRequired = false,
                    databaseId = dbId,
                    errorCode = "DATA_MISMATCH",
                    rawMessage = "Write/read probe verification mismatch on $dbId (exists=${snap.exists()}, testedAtMs=$confirmedTs, expected=$nowMs).",
                    testedAtMs = nowMs
                )
            } else {
                DefaultDbPreflightResult(
                    passed = true,
                    isBillingRequired = false,
                    databaseId = dbId,
                    errorCode = "OK",
                    rawMessage = "1 write and 1 server read succeeded on $dbId.",
                    testedAtMs = nowMs
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val raw = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
            val code = (e as? FirebaseFirestoreException)?.code?.name
                ?: com.example.util.FirestoreSyncErrorHelper.buildRawErrorDetails(
                    error = e,
                    fallbackMessage = raw,
                    collectionName = "migration_status",
                    operation = "preflight_probe"
                ).errorCode
            val billing = DefaultDbPreflightResult.isBillingErrorMessage(code, raw)
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            DataSyncManager.recordError(
                errorMsg = raw,
                details = e.stackTraceToString(),
                error = e,
                collectionName = "migration_status",
                operation = "preflight_probe"
            )
            DefaultDbPreflightResult(
                passed = false,
                isBillingRequired = billing,
                databaseId = dbId,
                errorCode = code,
                rawMessage = raw,
                testedAtMs = nowMs
            )
        }
    }

    companion object {
        private const val TAG = "AmarDukanFirestore"
        private const val WIPE_BATCH_SIZE = 400

        @Volatile
        private var INSTANCE: FirestoreManager? = null

        fun getInstance(context: Context): FirestoreManager {
            return INSTANCE ?: synchronized(this) {
                val instance = FirestoreManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }
}
