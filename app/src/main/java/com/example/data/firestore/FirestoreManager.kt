package com.example.data.firestore

import android.content.Context
import android.util.Log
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
import com.example.data.model.Offer
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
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
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.util.concurrent.ConcurrentHashMap
import com.example.util.BatchPayloadItem
import com.example.util.CloudServerDiagnostics
import com.example.util.QuotaBudgetEngine
import com.example.util.QuotaCircuitBreaker
import com.example.util.QuotaResetCalculator
import com.example.util.TransferBatchPolicy
import com.example.util.TransferCloudBatchCheckpoint
import com.example.util.TransferCloudProgress
import com.example.util.TransferCloudUploadReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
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
    val freeDeliveryAbovePaise: Long? = null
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
    val expenses: List<Expense> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val stockOuts: List<StockOutEntry> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val purchasesWithItems: List<Pair<Purchase, List<PurchaseItem>>> = emptyList(),
    val returnsWithItems: List<Pair<SaleReturn, List<ReturnItem>>> = emptyList()
) {
    val totalPendingEntities: Int
        get() = products.size + batches.size + customers.size + salesWithItems.size +
            expenses.size + ledgerEntries.size + stockOuts.size + suppliers.size +
            purchasesWithItems.size + returnsWithItems.size
}

data class CommittedPendingBatch(
    val productIds: Set<String> = emptySet(),
    val mirroredCatalogProductIds: Set<String> = emptySet(),
    val batchIds: Set<String> = emptySet(),
    val customerIds: Set<String> = emptySet(),
    val saleIds: Set<String> = emptySet(),
    val expenseIds: Set<String> = emptySet(),
    val ledgerIds: Set<String> = emptySet(),
    val stockOutIds: Set<String> = emptySet(),
    val supplierIds: Set<String> = emptySet(),
    val purchaseIds: Set<String> = emptySet(),
    val returnIds: Set<String> = emptySet(),
    val writeOpsCount: Int = 0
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
        val extra = mirrorDetails?.takeIf { it.hasAnyDetail }?.toFirestoreFieldsMap().orEmpty()
        return if (extra.isEmpty()) ledgerEntryToMap(entry) else ledgerEntryToMap(entry) + extra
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

    // Snapshot listeners flow for Products
    fun streamProducts(): Flow<RemoteSnapshot<List<Product>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            DataSyncManager.recordError("Firestore not initialized", "Missing google-services.json")
            close()
            return@callbackFlow
        }

        val registration: ListenerRegistration = firestore.collection("products")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Products snapshot error", error)
                    if (handleListenerError("Products", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(error)
                    DataSyncManager.recordError("Product sync: ${friendly.messageEn}", error.stackTraceToString(), error)
                    return@addSnapshotListener
                }

                if (snapshot != null) {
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

    // Snapshot listeners flow for Customers
    fun streamCustomers(): Flow<RemoteSnapshot<List<Customer>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        val registration = firestore.collection("customers")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Customers snapshot error", error)
                    if (handleListenerError("Customers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(error)
                    DataSyncManager.recordError("Customer sync: ${friendly.messageEn}", error.stackTraceToString(), error)
                    return@addSnapshotListener
                }

                if (snapshot != null) {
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

    // Snapshot listeners flow for Suppliers
    fun streamSuppliers(): Flow<RemoteSnapshot<List<Supplier>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("suppliers")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Suppliers", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Supplier sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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

    // Snapshot listeners flow for Purchases (optionally bounded to recent window to save Spark read quota)
    fun streamPurchases(sinceMillis: Long? = null): Flow<RemoteSnapshot<List<Purchase>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("purchases")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        val registration = query
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Purchases", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Purchase sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(
                        RemoteSnapshot(
                            snapshot.documents.mapNotNull { docToPurchase(it) },
                            snapshot.metadata.isFromCache
                        )
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sales (including embedded items array; bounded to recent window when sinceMillis != null)
    fun streamSalesWithItems(sinceMillis: Long? = null): Flow<RemoteSnapshot<Pair<List<Sale>, List<SaleItem>>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("sales")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        val registration = query
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Sales", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Sales sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val salesList = mutableListOf<Sale>()
                    val embeddedItems = mutableListOf<SaleItem>()
                    for (doc in snapshot.documents) {
                        docToSale(doc)?.let { sale ->
                            salesList.add(sale)
                            embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                        }
                    }
                    trySend(RemoteSnapshot(salesList to embeddedItems, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sales
    fun streamSales(): Flow<List<Sale>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("sales")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Sales sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToSale(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sale Items
    fun streamSaleItems(): Flow<RemoteSnapshot<List<SaleItem>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("sale_items")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Sale items sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
    fun streamExpenses(): Flow<RemoteSnapshot<List<Expense>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("expenses")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Expenses", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Expense sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
    fun streamStockOuts(sinceMillis: Long? = null): Flow<RemoteSnapshot<List<StockOutEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("stock_out_entries")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        val registration = query
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("StockOuts", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Stock-out sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
    fun streamLedgerEntries(sinceMillis: Long? = null): Flow<RemoteSnapshot<List<LedgerEntry>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val base = firestore.collection("ledger_entries")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        val registration = query
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Ledger", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Ledger sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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

    // Snapshot listeners flow for Product Batches
    fun streamBatches(): Flow<RemoteSnapshot<List<ProductBatch>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("product_batches")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("Batches", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Batches sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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

    // Snapshot listeners flow for Payment Claims across customers/{id}/payment_claims
    fun streamPaymentClaims(): Flow<RemoteSnapshot<List<PaymentClaim>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collectionGroup("payment_claims")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("PaymentClaims", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Payment claims sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
    fun streamKhataRequests(): Flow<RemoteSnapshot<List<KhataRequest>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("khata_requests")
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("KhataRequests", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Khata requests sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val requests = snapshot.documents
                        .mapNotNull { docToKhataRequest(it) }
                        .sortedByDescending { maxOf(it.reviewedAt, it.requestedAt) }
                    trySend(RemoteSnapshot(requests, snapshot.metadata.isFromCache))
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listener for APPROVED online customer accounts (MetadataChanges.EXCLUDE, no polling)
    fun streamApprovedCustomerAccounts(): Flow<RemoteSnapshot<List<CustomerAccountLink>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("customer_accounts")
            .whereEqualTo("khataStatus", KhataRequest.STATUS_APPROVED)
            .addSnapshotListener(snapshotExecutor, MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    if (handleListenerError("ApprovedCustomerAccounts", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Approved Khata accounts sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
                    .get()
                    .await()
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
    fun streamOrders(): Flow<RemoteSnapshot<List<OnlineOrder>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("orders")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Orders snapshot error", error)
                    if (handleListenerError("Orders", error)) {
                        close()
                        return@addSnapshotListener
                    }
                    DataSyncManager.recordError("Orders sync error: ${error.message}", error.stackTraceToString())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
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
                firestore.collection("orders").get(Source.SERVER).await()
            } catch (_: Exception) {
                firestore.collection("orders").get().await()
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
                val orderSnap = transaction.get(orderDocRef)
                val serverOrderStatus = orderSnap.getString("status")?.trim().orEmpty()
                if (com.example.util.OnlineOrderSaleHelper.isCompletedStatus(serverOrderStatus)) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already completed.")
                }
                if (com.example.util.OnlineOrderSaleHelper.isCancelledOrRejectedStatus(serverOrderStatus)) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already cancelled.")
                }

                val saleSnap = transaction.get(saleDocRef)
                if (saleSnap.exists()) {
                    throw IllegalStateException("Order #${plan.orderRefId} is already completed.")
                }

                val resolvedProducts = plan.updatedProducts.map { prod ->
                    val prodRef = firestore.collection("products").document(prod.id)
                    val prodSnap = transaction.get(prodRef)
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
                    val custSnap = transaction.get(custRef)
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

    // Delete Product + its public_catalog mirror + its product_full_images doc in the same Firestore WriteBatch
    suspend fun deleteProduct(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        if (id.isBlank()) {
            return Result.failure(IllegalArgumentException("Product ID is blank"))
        }
        return try {
            val batch = firestore.batch()
            batch.delete(firestore.collection("products").document(id))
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
                .get()
                .await()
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
        catalogMirrorProducts: List<Product> = emptyList()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()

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

            val allEntries = buildList {
                if (ledgerEntry != null) add(ledgerEntry)
                addAll(ledgerEntries)
            }
            val configuredModes = com.example.data.store.StoreInfoManager.currentPaymentModes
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

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Atomic sale commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Delete Sale, its SaleItems, linked LedgerEntries (and public_ledger mirror) from Firestore
    suspend fun deleteSale(
        saleId: String,
        itemIds: List<String> = emptyList(),
        ledgerEntryIds: List<String> = emptyList(),
        customerId: String = "",
        updatedCustomer: Customer? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val allItemIds = itemIds.filter { it.isNotBlank() }.toMutableSet()
            try {
                val querySnap = firestore.collection("sale_items")
                    .whereEqualTo("saleId", saleId)
                    .get()
                    .await()
                querySnap.documents.forEach { allItemIds.add(it.id) }
            } catch (_: Exception) {
            }

            val allLedgerIds = ledgerEntryIds.filter { it.isNotBlank() }.toMutableSet()
            var resolvedCustomerId = customerId.trim()
            try {
                val ledgerSnap = firestore.collection("ledger_entries")
                    .whereEqualTo("referenceId", saleId)
                    .get()
                    .await()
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
            refsToDelete += firestore.collection("sales").document(saleId)
            allItemIds.forEach { itemId ->
                refsToDelete += firestore.collection("sale_items").document(itemId)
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
            DataSyncManager.recordError("Delete sale error: ${e.message}", error = e)
            Result.failure(e)
        }
    }

    private fun docToSaleReturn(doc: DocumentSnapshot): SaleReturn? {
        return try {
            val data = doc.data ?: return null
            SaleReturn(
                id = (data["id"] as? String)?.ifBlank { doc.id } ?: doc.id,
                saleId = data["saleId"] as? String ?: "",
                voucherNumber = (data["voucherNumber"] as? String)?.ifBlank { doc.id } ?: doc.id,
                datetime = (data["datetime"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                customerId = data["customerId"] as? String ?: "",
                customerName = data["customerName"] as? String ?: "Walk-in Customer",
                totalRefundAmount = (data["totalRefundAmount"] as? Number)?.toDouble() ?: 0.0,
                paymentMode = data["paymentMode"] as? String ?: "CASH",
                type = data["type"] as? String ?: "RETURN",
                note = data["note"] as? String ?: "",
                staffId = data["staffId"] as? String ?: "",
                staffName = data["staffName"] as? String ?: "",
                needsSync = false
            )
        } catch (_: Exception) {
            null
        }
    }

    // Stream SaleReturns from Firestore (optionally bounded to recent window)
    fun streamSaleReturns(sinceMillis: Long? = null): Flow<RemoteSnapshot<List<SaleReturn>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }
        val base = firestore.collection("sales_returns")
        val query = if (sinceMillis != null) base.whereGreaterThanOrEqualTo("datetime", sinceMillis) else base
        val listener = query.addSnapshotListener(snapshotExecutor) { snapshot, error ->
            if (error != null) {
                if (handleListenerError("SaleReturns", error)) {
                    close()
                    return@addSnapshotListener
                }
                Log.w(TAG, "streamSaleReturns listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null) {
                val list = snapshot.documents.mapNotNull { docToSaleReturn(it) }
                trySend(RemoteSnapshot(list, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { listener.remove() }
    }

    // Stream ReturnItems from Firestore
    fun streamReturnItems(): Flow<RemoteSnapshot<List<ReturnItem>>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("return_items").addSnapshotListener(snapshotExecutor) { snapshot, error ->
            if (error != null) {
                if (handleListenerError("ReturnItems", error)) {
                    close()
                    return@addSnapshotListener
                }
                Log.w(TAG, "streamReturnItems listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot != null) {
                val list = snapshot.documents.mapNotNull { doc ->
                    try {
                        val data = doc.data ?: return@mapNotNull null
                        ReturnItem(
                            id = (data["id"] as? String)?.ifBlank { doc.id } ?: doc.id,
                            returnId = data["returnId"] as? String ?: "",
                            productId = data["productId"] as? String ?: "",
                            productNameEn = data["productNameEn"] as? String ?: "",
                            productNameBn = data["productNameBn"] as? String ?: "",
                            unitType = data["unitType"] as? String ?: "piece",
                            quantity = (data["quantity"] as? Number)?.toDouble() ?: 0.0,
                            unitPrice = (data["unitPrice"] as? Number)?.toDouble() ?: 0.0,
                            subtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0,
                            action = data["action"] as? String ?: "refund"
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
                trySend(RemoteSnapshot(list, snapshot.metadata.isFromCache))
            }
        }
        awaitClose { listener.remove() }
    }

    // Push local SaleReturn + ReturnItems atomically in a single WriteBatch
    suspend fun pushSaleReturn(saleReturn: com.example.data.model.SaleReturn, items: List<com.example.data.model.ReturnItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            val returnMap = mapOf(
                "id" to saleReturn.id,
                "saleId" to saleReturn.saleId,
                "voucherNumber" to saleReturn.voucherNumber.ifBlank { saleReturn.id },
                "datetime" to saleReturn.datetime,
                "customerId" to saleReturn.customerId,
                "customerName" to saleReturn.customerName,
                "totalRefundAmount" to saleReturn.totalRefundAmount,
                "paymentMode" to saleReturn.paymentMode,
                "type" to saleReturn.type,
                "note" to saleReturn.note,
                "staffId" to saleReturn.staffId,
                "staffName" to saleReturn.staffName
            )
            batch.set(firestore.collection("sales_returns").document(saleReturn.id), returnMap, SetOptions.merge())
            for (item in items) {
                val linkedReturnId = item.returnId.ifBlank { saleReturn.id }
                val itemMap = mapOf(
                    "id" to item.id,
                    "returnId" to linkedReturnId,
                    "productId" to item.productId,
                    "productNameEn" to item.productNameEn,
                    "productNameBn" to item.productNameBn,
                    "unitType" to item.unitType,
                    "quantity" to item.quantity,
                    "unitPrice" to item.unitPrice,
                    "subtotal" to item.subtotal,
                    "action" to item.action
                )
                batch.set(firestore.collection("return_items").document(item.id), itemMap, SetOptions.merge())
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
                    .get()
                    .await()
                querySnap.documents.forEach { allItemIds.add(it.id) }
            } catch (_: Exception) {
            }

            val allLedgerIds = ledgerEntryIds.filter { it.isNotBlank() }.toMutableSet()
            var resolvedCustomerId = customerId.trim()
            try {
                val ledgerSnap = firestore.collection("ledger_entries")
                    .whereEqualTo("referenceId", returnId)
                    .get()
                    .await()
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
            val batch = firestore.batch()
            batch.delete(firestore.collection("customers").document(id))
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
        updatedCustomer: Customer
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        val customerId = claim.customerId.trim()
        if (customerId.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing customer ID on payment claim"))
        }
        return try {
            val batch = firestore.batch()
            val claimRef = firestore.collection("customers")
                .document(customerId)
                .collection("payment_claims")
                .document(claim.id)
            batch.set(
                claimRef,
                mapOf(
                    "status" to "approved",
                    "confirmedAt" to claim.confirmedAt,
                    "confirmedBy" to confirmedBy,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )

            val ledgerMap = ledgerEntryToMap(ledgerEntry)
            val claimMirrorDetails = com.example.util.KhataEntryDetailsHelper.buildForPayment(
                entry = ledgerEntry,
                rawPaymentMode = com.example.data.model.PaymentModeRegistry.ID_UPI,
                configuredPaymentModes = com.example.data.store.StoreInfoManager.currentPaymentModes
            )
            batch.set(
                firestore.collection("ledger_entries").document(ledgerEntry.id),
                ledgerMap,
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("customers")
                    .document(updatedCustomer.id)
                    .collection("public_ledger")
                    .document(ledgerEntry.id),
                buildPublicLedgerEntryMap(ledgerEntry, claimMirrorDetails),
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("customers").document(updatedCustomer.id),
                customerToMap(updatedCustomer),
                SetOptions.merge()
            )
            appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
            appendPrivateKhataEntryToBatch(firestore, batch, ledgerEntry, claimMirrorDetails)

            batch.commit().await()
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

    // Push local Purchase
    suspend fun pushPurchase(purchase: Purchase, items: List<PurchaseItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val purchaseMap = purchaseToMap(purchase)
            firestore.collection("purchases").document(purchase.id).set(purchaseMap, SetOptions.merge()).await()
            for (item in items) {
                val itemMap = purchaseItemToMap(item)
                firestore.collection("purchase_items").document(item.id).set(itemMap, SetOptions.merge()).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push purchase error: ${e.message}", e.stackTraceToString(), e)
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
     * and updates the supplier's recalculated balance in a single Firestore WriteBatch.
     */
    suspend fun deletePurchaseWithLedgerAtomically(
        purchaseId: String,
        linkedLedgerEntries: List<LedgerEntry>,
        updatedSupplier: Supplier?
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.delete(firestore.collection("purchases").document(purchaseId))
            for (entry in linkedLedgerEntries) {
                batch.delete(firestore.collection("ledger_entries").document(entry.id))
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
            DataSyncManager.recordError("Delete purchase with ledger error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    // Push local Expense
    suspend fun pushExpense(expense: Expense): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = expenseToMap(expense)
            firestore.collection("expenses").document(expense.id).set(map, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            DataSyncManager.recordError("Push expense error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(id: String): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            firestore.collection("expenses").document(id).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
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
        mirrorDetails: com.example.util.KhataMirrorDetails? = null
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("customers").document(updatedCustomer.id),
                customerToMap(updatedCustomer),
                SetOptions.merge()
            )
            appendPrivateKhataSummaryToBatch(firestore, batch, updatedCustomer)
            val ledgerMap = ledgerEntryToMap(entry)
            batch.set(
                firestore.collection("ledger_entries").document(entry.id),
                ledgerMap,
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
            DataSyncManager.recordError("Atomic customer ledger commit error: ${e.message}", e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates supplier balance and writes `ledger_entries/{id}` in a single WriteBatch.
     */
    suspend fun commitSupplierLedgerAndBalanceAtomically(
        updatedSupplier: Supplier,
        entry: LedgerEntry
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
            for (entry in entriesToDelete) {
                ops.add {
                    delete(firestore.collection("ledger_entries").document(entry.id))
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
            val batch = firestore.batch()
            batch.delete(firestore.collection("ledger_entries").document(entry.id))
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
        freeDeliveryAbovePaise: Long? = null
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

    /**
     * Streams the saved store profile (storeName, address, phone, upiVpa) from Firestore.
     * `upiVpa` is read STRICTLY ONLY from `store_settings/main_store_profile` (never from legacy docs)
     * and validated via [com.example.util.UpiQrUrlBuilder.isValidUpiVpa].
     */
    fun streamStoreSettings(): Flow<StoreSettingsProfile> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        val listener: ListenerRegistration = firestore.collection("store_settings")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Store settings snapshot listener error: ${error.message}")
                    if (handleListenerError("StoreSettings", error)) {
                        close()
                    }
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents.orEmpty()
                if (docs.isEmpty()) {
                    trySend(StoreSettingsProfile())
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
                    freeDeliveryAbovePaise = parsedFreeDeliveryAbovePaise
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
                            firestore.collection("products").count().get(AggregateSource.SERVER).await().count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("products.count()")
                        throw e
                    }
                }
                val batchesDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("product_batches").count().get(AggregateSource.SERVER).await().count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("product_batches.count()")
                        throw e
                    }
                }
                val customersDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("customers").count().get(AggregateSource.SERVER).await().count.toInt()
                        }
                    } catch (e: Exception) {
                        currentOp.set("customers.count()")
                        throw e
                    }
                }
                val salesDeferred = async {
                    try {
                        withTimeout(20_000L) {
                            firestore.collection("sales").count().get(AggregateSource.SERVER).await().count.toInt()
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
            val snap = firestore.collection("products").get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToProduct(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchProductsFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchBatchesFromServer(): Result<List<ProductBatch>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("product_batches").get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToBatch(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchBatchesFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchCustomersFromServer(): Result<List<Customer>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("customers").get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToCustomer(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchCustomersFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchSuppliersFromServer(): Result<List<Supplier>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("suppliers").get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToSupplier(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchSuppliersFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchExpensesFromServer(): Result<List<Expense>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val snap = firestore.collection("expenses").get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToExpense(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchExpensesFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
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
            val snap = query.get(Source.SERVER).await()
            val salesList = mutableListOf<Sale>()
            val embeddedItems = mutableListOf<SaleItem>()
            for (doc in snap.documents) {
                docToSale(doc)?.let { sale ->
                    salesList.add(sale)
                    embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
                }
            }
            // Only fetch legacy sale_items by exact saleId chunks (never scan entire sale_items collection).
            val saleIdsWithEmbedded = embeddedItems.map { it.saleId }.toSet()
            val missingSaleIds = salesList.map { it.id }.filter { it !in saleIdsWithEmbedded }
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
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchSalesWithItemsFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchLedgerEntriesFromServer(
        sinceMillis: Long? = null,
        maxDocs: Int = 300
    ): Result<List<LedgerEntry>> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            val base = firestore.collection("ledger_entries")
            val query = if (sinceMillis != null) {
                base.whereGreaterThanOrEqualTo("datetime", sinceMillis)
                    .orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            } else {
                base.orderBy("datetime", Query.Direction.DESCENDING)
                    .limit(maxDocs.toLong())
            }
            val snap = query.get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToLedgerEntry(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchLedgerEntriesFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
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
            val snap = query.get(Source.SERVER).await()
            Result.success(snap.documents.mapNotNull { docToStockOut(it) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (QuotaResetCalculator.isHardQuotaExhaustedThrowable(e)) {
                QuotaCircuitBreaker.tripOnQuotaError(appContext, e.message)
            }
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "fetchStockOutsFromServer failed: ${e.message}")
            Result.failure(IllegalStateException(friendly.messageEn, e))
        }
    }

    suspend fun fetchRemoteDataWipeEpochFromServer(): Result<Long> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            ensureNetworkEnabled()
            val doc = firestore.collection("store_settings")
                .document("main_store_profile")
                .get(Source.SERVER)
                .await()
            val epoch = if (doc.exists()) {
                (doc.get("dataWipeEpoch") as? Number)?.toLong() ?: 0L
            } else {
                0L
            }
            Result.success(epoch)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "fetchRemoteDataWipeEpochFromServer failed: ${e.message}")
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Result.failure(IllegalStateException(friendly.messageEn, e))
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
            it.partyType.equals("CUSTOMER", ignoreCase = true) && it.partyId.isNotBlank()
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
            DataSyncManager.recordError("Backfill failed: ${e.message}", e.stackTraceToString(), e)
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
            DataSyncManager.recordError("Khata item backfill failed: ${e.message}", e.stackTraceToString(), e)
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
                val serverSnap = catalogCol.get(Source.SERVER).await()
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
            DataSyncManager.recordError("Publish online catalog failed: ${e.message}", e.stackTraceToString(), e)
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
                    mapOf("isOnlineVisible" to true),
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
            DataSyncManager.recordError("Enable online visibility failed: ${e.message}", e.stackTraceToString(), e)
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
                .get()
                .await()
            val list = mutableListOf<CloudBackupSnapshotInfo>()
            for (doc in snap.documents) {
                val gzipChunk0 = doc.getString("payloadGzipBase64")
                val resolvedJson = if (!gzipChunk0.isNullOrBlank()) {
                    val chunkCount = (doc.getLong("chunkCount") ?: 1L).toInt().coerceAtLeast(1)
                    val chunks = mutableListOf(gzipChunk0)
                    var missingChunk = false
                    if (chunkCount > 1) {
                        for (idx in 1 until chunkCount) {
                            val chunkDoc = firestore.collection("cloud_backup_snapshots")
                                .document("${doc.id}_chunk_$idx")
                                .get()
                                .await()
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
        val id = doc.id
        val data = doc.data ?: return null

        return Customer(
            id = id,
            name = data["name"]?.toString() ?: "",
            phone = data["phone"]?.toString() ?: "",
            balance = (data["balance"] as? Number)?.toDouble() ?: 0.0,
            photoUri = data["photoUri"]?.toString() ?: "",
            creditLimit = (data["creditLimit"] as? Number)?.toDouble() ?: 5000.0,
            shareToken = data["shareToken"]?.toString() ?: "",
            interestExempt = data["interestExempt"] as? Boolean ?: false,
            customInterestRate = (data["customInterestRate"] as? Number)?.toDouble() ?: 0.0,
            customGracePeriodDays = (data["customGracePeriodDays"] as? Number)?.toInt() ?: 0,
            needsSync = false
        )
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
        val id = doc.id
        val data = doc.data ?: return null

        return LedgerEntry(
            id = id,
            partyType = data["partyType"]?.toString() ?: "CUSTOMER",
            partyId = data["partyId"]?.toString() ?: "",
            partyName = data["partyName"]?.toString() ?: "",
            type = data["type"]?.toString() ?: "DEBIT",
            amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
            datetime = (data["datetime"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            note = data["note"]?.toString() ?: "",
            referenceId = data["referenceId"]?.toString() ?: "",
            dueDate = data["dueDate"]?.toString() ?: "",
            needsSync = false
        )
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
        "bulkPrice" to product.bulkPrice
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
        "customGracePeriodDays" to customer.customGracePeriodDays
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
            "billLinkSharedAtMs" to sale.billLinkSharedAtMs
        )
        if (items.isNotEmpty()) {
            base["items"] = items.map { saleItemToMap(it) }
        }
        return base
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
        "stockOutNotes" to expense.stockOutNotes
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
        "linkedExpenseId" to entry.linkedExpenseId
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
        "dueDate" to entry.dueDate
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
        "mfgDate" to batch.mfgDate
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
        "photoUri" to supplier.photoUri
    )

    private fun purchaseToMap(purchase: Purchase): Map<String, Any?> = mapOf(
        "id" to purchase.id,
        "datetime" to purchase.datetime,
        "supplierId" to purchase.supplierId,
        "supplierName" to purchase.supplierName,
        "totalAmount" to purchase.totalAmount,
        "amountPaid" to purchase.amountPaid,
        "paidVia" to purchase.paidVia,
        "dueAmount" to purchase.dueAmount,
        "previousBalance" to purchase.previousBalance,
        "paymentMode" to purchase.paymentMode,
        "notes" to purchase.notes,
        "billPhotos" to com.example.util.BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson)
    )

    private fun purchaseItemToMap(item: PurchaseItem): Map<String, Any?> = mapOf(
        "id" to item.id,
        "purchaseId" to item.purchaseId,
        "productId" to item.productId,
        "productName" to item.productName,
        "quantity" to item.quantity,
        "unitCost" to item.unitCost,
        "subtotal" to item.subtotal,
        "batchNumber" to item.batchNumber,
        "expiryDate" to item.expiryDate
    )

    private fun docToOnlineOrder(doc: DocumentSnapshot): OnlineOrder? {
        val id = doc.id
        val data = doc.data ?: return null

        val rawItems = (data["items"] as? List<*>) ?: emptyList<Any?>()
        val parsedItems = rawItems.mapNotNull { entry ->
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
            billLinkSharedAtMs = (data["billLinkSharedAtMs"] as? Number)?.toLong() ?: 0L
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

    fun streamEmployees(): Flow<List<Employee>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("employees")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Employees snapshot error: ${error.message}")
                    if (handleListenerError("Employees", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        Employee(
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
                    trySend(list)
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
                "updatedAt" to System.currentTimeMillis()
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

    fun streamAttendance(): Flow<List<EmployeeAttendance>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("employee_attendance")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Attendance snapshot error: ${error.message}")
                    if (handleListenerError("Attendance", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        EmployeeAttendance(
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
                    trySend(list)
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
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("employee_attendance").document(entry.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushAttendance failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamSalaryDues(): Flow<List<EmployeeSalaryDue>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("employee_salary_dues")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryDues snapshot error: ${error.message}")
                    if (handleListenerError("SalaryDues", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        EmployeeSalaryDue(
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
                    trySend(list)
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
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("employee_salary_dues").document(due.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushSalaryDue failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamSalaryPayments(): Flow<List<EmployeeSalaryPayment>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("employee_salary_payments")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryPayments snapshot error: ${error.message}")
                    if (handleListenerError("SalaryPayments", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        EmployeeSalaryPayment(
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
                    trySend(list)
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
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("employee_salary_payments").document(payment.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushSalaryPayment failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun streamEmployeeAdvances(): Flow<List<EmployeeAdvance>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("employee_advances")
            .addSnapshotListener(snapshotExecutor) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "EmployeeAdvances snapshot error: ${error.message}")
                    if (handleListenerError("EmployeeAdvances", error)) close()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        EmployeeAdvance(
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
                    trySend(list)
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
                "updatedAt" to System.currentTimeMillis()
            )
            firestore.collection("employee_advances").document(advance.id).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.w(TAG, "pushEmployeeAdvance failed: ${e.message}")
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
                    .get(Source.SERVER)
                    .await()
                (settingsDoc.get("dataWipeEpoch") as? Number)?.toLong() ?: 0L
            } catch (_: Exception) {
                0L
            }

            // 1. Delete nested customer subcollections (public_ledger, payment_claims) before parent customers
            onProgress("customers_subcollections", totalDeleted)
            val customerDocs = firestore.collection("customers").get(Source.SERVER).await().documents
            val subRefs = mutableListOf<DocumentReference>()
            for (custDoc in customerDocs) {
                for (subName in com.example.util.StoreWipePolicy.CUSTOMER_SUBCOLLECTIONS) {
                    val subSnap = custDoc.reference.collection(subName).get(Source.SERVER).await()
                    subRefs.addAll(subSnap.documents.map { it.reference })
                }
            }
            if (subRefs.isNotEmpty()) {
                totalDeleted += deleteRefsInBatches(subRefs, "customers_subcollections", totalDeleted)
            }

            // Also sweep orphaned payment_claims via collectionGroup (already enabled in rules)
            val cgPaymentClaims = firestore.collectionGroup("payment_claims").get(Source.SERVER).await()
            if (!cgPaymentClaims.isEmpty) {
                val extraRefs = cgPaymentClaims.documents.map { it.reference }
                totalDeleted += deleteRefsInBatches(extraRefs, "payment_claims", totalDeleted)
            }

            // Best-effort sweep of orphaned public_ledger docs if collectionGroup read is permitted
            try {
                val cgPublicLedger = firestore.collectionGroup("public_ledger").get(Source.SERVER).await()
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
                    firestore.collection(collectionName).get(Source.SERVER).await().documents.map { it.reference }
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
                    val refs = firestore.collection(collectionName).get(Source.SERVER).await()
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

        for (p in plan.purchasesToUpsert) {
            if (p.id.isNotBlank()) {
                val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(p.billPhotosJson)
                val safePurchase = if (safePhotos == p.billPhotosJson) p else p.copy(billPhotosJson = safePhotos)
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("purchases").document(p.id),
                        data = purchaseToMap(safePurchase),
                        approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + safePurchase.billPhotosJson.length,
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

        for (ret in plan.saleReturnsToUpsert) {
            if (ret.id.isNotBlank()) {
                val returnMap = mapOf(
                    "id" to ret.id,
                    "saleId" to ret.saleId,
                    "voucherNumber" to ret.voucherNumber.ifBlank { ret.id },
                    "datetime" to ret.datetime,
                    "customerId" to ret.customerId,
                    "customerName" to ret.customerName,
                    "totalRefundAmount" to ret.totalRefundAmount,
                    "paymentMode" to ret.paymentMode,
                    "type" to ret.type,
                    "note" to ret.note,
                    "staffId" to ret.staffId,
                    "staffName" to ret.staffName
                )
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("sales_returns").document(ret.id),
                        data = returnMap,
                        entityKind = "sale_return",
                        entityId = ret.id
                    )
                )
            }
        }

        for (ri in plan.returnItemsToUpsert) {
            if (ri.id.isNotBlank()) {
                val itemMap = mapOf(
                    "id" to ri.id,
                    "returnId" to ri.returnId,
                    "productId" to ri.productId,
                    "productNameEn" to ri.productNameEn,
                    "productNameBn" to ri.productNameBn,
                    "unitType" to ri.unitType,
                    "quantity" to ri.quantity,
                    "unitPrice" to ri.unitPrice,
                    "subtotal" to ri.subtotal,
                    "action" to ri.action
                )
                recordOps.add(
                    BatchWriteOp(
                        ref = firestore.collection("return_items").document(ri.id),
                        data = itemMap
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
        maxWritesBudget: Int,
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

        if (maxWritesBudget <= 0) {
            return PendingBatchSyncResult(
                remainingEntitiesEstimate = payload.totalPendingEntities,
                budgetReached = true
            )
        }

        data class RawOp(
            val ref: DocumentReference,
            val data: Map<String, Any?>,
            val merge: Boolean = true
        )

        data class AtomicUnit(
            val kind: String,
            val id: String,
            val mirrorProductId: String? = null,
            val ops: List<RawOp>,
            val approxBytes: Int
        )

        val buckets = mutableListOf<List<AtomicUnit>>()

        // 1. Products (+ optional public_catalog mirror kept atomic with product)
        if (payload.products.isNotEmpty()) {
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)
            val list = payload.products.mapNotNull { product ->
                if (product.id.isBlank()) return@mapNotNull null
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

        // 7. Ledger Entries (+ customer public_ledger mirror)
        if (payload.ledgerEntries.isNotEmpty()) {
            val list = payload.ledgerEntries.mapNotNull { entry ->
                if (entry.id.isBlank()) return@mapNotNull null
                val ledgerMap = ledgerEntryToMap(entry)
                val ops = mutableListOf(
                    RawOp(firestore.collection("ledger_entries").document(entry.id), ledgerMap)
                )
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(entry)) {
                    ops.add(
                        RawOp(
                            firestore.collection("customers")
                                .document(entry.partyId)
                                .collection("public_ledger")
                                .document(entry.id),
                            ledgerMap
                        )
                    )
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

        // 8. Purchases (+ purchase_items)
        if (payload.purchasesWithItems.isNotEmpty()) {
            val list = payload.purchasesWithItems.mapNotNull { (purch, items) ->
                if (purch.id.isBlank()) return@mapNotNull null
                val safePhotos = TransferBatchPolicy.sanitizeInlineMediaForCloud(purch.billPhotosJson)
                val safePurch = if (safePhotos == purch.billPhotosJson) purch else purch.copy(billPhotosJson = safePhotos)
                val ops = mutableListOf(
                    RawOp(firestore.collection("purchases").document(safePurch.id), purchaseToMap(safePurch))
                )
                for (pi in items) {
                    if (pi.id.isNotBlank()) {
                        ops.add(RawOp(firestore.collection("purchase_items").document(pi.id), purchaseItemToMap(pi)))
                    }
                }
                AtomicUnit(
                    kind = "purchase",
                    id = safePurch.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size + safePurch.billPhotosJson.length
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 9. Sale Returns (+ return_items)
        if (payload.returnsWithItems.isNotEmpty()) {
            val list = payload.returnsWithItems.mapNotNull { (ret, items) ->
                if (ret.id.isBlank()) return@mapNotNull null
                val retMap = mapOf(
                    "id" to ret.id,
                    "saleId" to ret.saleId,
                    "voucherNumber" to ret.voucherNumber.ifBlank { ret.id },
                    "datetime" to ret.datetime,
                    "customerId" to ret.customerId,
                    "customerName" to ret.customerName,
                    "totalRefundAmount" to ret.totalRefundAmount,
                    "paymentMode" to ret.paymentMode,
                    "type" to ret.type,
                    "note" to ret.note,
                    "staffId" to ret.staffId,
                    "staffName" to ret.staffName
                )
                val ops = mutableListOf(
                    RawOp(firestore.collection("sales_returns").document(ret.id), retMap)
                )
                for (ri in items) {
                    if (ri.id.isNotBlank()) {
                        val itemMap = mapOf(
                            "id" to ri.id,
                            "returnId" to ri.returnId,
                            "productId" to ri.productId,
                            "productNameEn" to ri.productNameEn,
                            "productNameBn" to ri.productNameBn,
                            "unitType" to ri.unitType,
                            "quantity" to ri.quantity,
                            "unitPrice" to ri.unitPrice,
                            "subtotal" to ri.subtotal,
                            "action" to ri.action
                        )
                        ops.add(RawOp(firestore.collection("return_items").document(ri.id), itemMap))
                    }
                }
                AtomicUnit(
                    kind = "return",
                    id = ret.id,
                    ops = ops,
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES * ops.size
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        // 10. POS Sales (with embedded line items -> 1 write per bill!)
        if (payload.salesWithItems.isNotEmpty()) {
            val list = payload.salesWithItems.mapNotNull { (sale, items) ->
                if (sale.id.isBlank()) return@mapNotNull null
                AtomicUnit(
                    kind = "sale",
                    id = sale.id,
                    ops = listOf(RawOp(firestore.collection("sales").document(sale.id), saleToMap(sale, items))),
                    approxBytes = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES + items.size * 260
                )
            }
            if (list.isNotEmpty()) buckets.add(list)
        }

        val interleaved = QuotaBudgetEngine.interleaveRoundRobin(
            buckets = buckets,
            slicePerBucket = QuotaBudgetEngine.DEFAULT_INTERLEAVE_SLICE
        )
        val totalEntities = interleaved.size
        val (chunks, truncatedByBudget) = QuotaBudgetEngine.chunkWithWriteBudget(
            items = interleaved,
            remainingWriteBudget = maxWritesBudget,
            opsOf = { it.ops.size },
            bytesOf = { it.approxBytes }
        )

        var committedWrites = 0
        var committedEntities = 0

        try {
            ensureNetworkEnabled()
            for (chunk in chunks) {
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
                        if (op.merge) {
                            batch.set(op.ref, op.data, SetOptions.merge())
                        } else {
                            batch.set(op.ref, op.data)
                        }
                        batchOps++
                    }
                }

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
                    expenseIds = chunk.filter { it.kind == "expense" }.map { it.id }.toSet(),
                    ledgerIds = chunk.filter { it.kind == "ledger" }.map { it.id }.toSet(),
                    stockOutIds = chunk.filter { it.kind == "stock_out" }.map { it.id }.toSet(),
                    supplierIds = chunk.filter { it.kind == "supplier" }.map { it.id }.toSet(),
                    purchaseIds = chunk.filter { it.kind == "purchase" }.map { it.id }.toSet(),
                    returnIds = chunk.filter { it.kind == "return" }.map { it.id }.toSet(),
                    writeOpsCount = batchOps
                )
                onBatchCommitted(committed)
            }

            return PendingBatchSyncResult(
                committedWrites = committedWrites,
                committedEntities = committedEntities,
                remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                budgetReached = truncatedByBudget,
                quotaExceeded = false,
                failed = false
            )
        } catch (e: TimeoutCancellationException) {
            val msg = "Sync batch timed out after ${perBatchTimeoutMs / 1000}s ($committedEntities/$totalEntities uploaded). Remaining records stay safely queued."
            Log.w(TAG, msg, e)
            DataSyncManager.recordError(msg, e.stackTraceToString(), e)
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
            val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
            Log.w(TAG, "pushPendingRecordsInMixedBatches stopped (quota=$isHardQuota): ${e.message}")
            DataSyncManager.recordError(friendly.messageEn, e.stackTraceToString(), e)
            return PendingBatchSyncResult(
                committedWrites = committedWrites,
                committedEntities = committedEntities,
                remainingEntitiesEstimate = (totalEntities - committedEntities).coerceAtLeast(0),
                quotaExceeded = isHardQuota,
                failed = true,
                errorMessage = friendly.messageEn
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
                        .get(Source.SERVER)
                        .await()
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
                    query.get(Source.SERVER).await()
                }
                if (snap.isEmpty) break
                val sales = mutableListOf<Sale>()
                val embeddedItems = mutableListOf<SaleItem>()
                for (doc in snap.documents) {
                    docToSale(doc)?.let { sale ->
                        sales.add(sale)
                        embeddedItems.addAll(extractEmbeddedSaleItems(doc, sale.id))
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
                val snap = withTimeout(15_000L) { query.get(Source.SERVER).await() }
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
                val snap = withTimeout(15_000L) { query.get(Source.SERVER).await() }
                if (snap.isEmpty) break
                val list = snap.documents.mapNotNull { docToPurchase(it) }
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
                val snap = withTimeout(15_000L) { query.get(Source.SERVER).await() }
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
                val snap = withTimeout(15_000L) { query.get(Source.SERVER).await() }
                if (snap.isEmpty) break
                val list = snap.documents.mapNotNull { docToSaleReturn(it) }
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
