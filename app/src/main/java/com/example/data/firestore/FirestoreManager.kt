package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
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
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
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

data class StoreSettingsProfile(
    val storeName: String = "",
    val storeNameBn: String = "",
    val address: String = "",
    val phone: String = "",
    val upiVpa: String = ""
)

class FirestoreManager private constructor(private val appContext: Context) {

    private val db: FirebaseFirestore?
        get() = if (isInitialized && hasAuthenticatedUser) FirebaseFirestore.getInstance() else null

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

    // Snapshot listeners flow for Products
    fun streamProducts(): Flow<List<Product>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            DataSyncManager.recordError("Firestore not initialized", "Missing google-services.json")
            close()
            return@callbackFlow
        }

        val registration: ListenerRegistration = firestore.collection("products")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Products snapshot error", error)
                    DataSyncManager.recordError("Product sync error: ${error.message}", error.stackTraceToString())
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    val products = snapshot.documents.mapNotNull { doc ->
                        docToProduct(doc)
                    }
                    trySend(products)
                    DataSyncManager.recordSuccess("Synced ${products.size} products from Firestore")
                }
            }

        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Customers
    fun streamCustomers(): Flow<List<Customer>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        val registration = firestore.collection("customers")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Customers snapshot error", error)
                    DataSyncManager.recordError("Customer sync error: ${error.message}", error.stackTraceToString())
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    val customers = snapshot.documents.mapNotNull { docToCustomer(it) }
                    trySend(customers)
                    DataSyncManager.recordSuccess("Synced ${customers.size} customers from Firestore")
                }
            }

        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Suppliers
    fun streamSuppliers(): Flow<List<Supplier>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("suppliers")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Supplier sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToSupplier(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Purchases
    fun streamPurchases(): Flow<List<Purchase>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("purchases")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Purchase sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToPurchase(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sales (including any embedded items array on pre-existing sales docs)
    fun streamSalesWithItems(): Flow<Pair<List<Sale>, List<SaleItem>>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("sales")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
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
                    trySend(salesList to embeddedItems)
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Sales
    fun streamSales(): Flow<List<Sale>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("sales")
            .addSnapshotListener { snapshot, error ->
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
    fun streamSaleItems(): Flow<List<SaleItem>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("sale_items")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Sale items sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToSaleItem(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Expenses
    fun streamExpenses(): Flow<List<Expense>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("expenses")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Expense sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToExpense(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Stock-Out Movements
    fun streamStockOuts(): Flow<List<StockOutEntry>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("stock_out_entries")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Stock-out sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToStockOut(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Ledger Entries
    fun streamLedgerEntries(): Flow<List<LedgerEntry>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("ledger_entries")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Ledger sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToLedgerEntry(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Product Batches
    fun streamBatches(): Flow<List<ProductBatch>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("product_batches")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Batches sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToBatch(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Payment Claims across customers/{id}/payment_claims
    fun streamPaymentClaims(): Flow<List<PaymentClaim>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collectionGroup("payment_claims")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DataSyncManager.recordError("Payment claims sync error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { docToPaymentClaim(it) })
                }
            }
        awaitClose { registration.remove() }
    }

    // Snapshot listeners flow for Incoming Online Orders
    fun streamOrders(): Flow<List<OnlineOrder>> = callbackFlow {
        val firestore = db ?: run { close(); return@callbackFlow }
        val registration = firestore.collection("orders")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Orders snapshot error", error)
                    DataSyncManager.recordError("Orders sync error: ${error.message}", error.stackTraceToString())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val orders = snapshot.documents
                        .mapNotNull { docToOnlineOrder(it) }
                        .sortedByDescending { it.createdAt }
                    trySend(orders)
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
            Log.e(TAG, "Manual orders refresh error", e)
            DataSyncManager.recordError("Orders refresh error: ${e.message}", e.stackTraceToString())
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
            Log.e(TAG, "Order status update error", e)
            DataSyncManager.recordError("Order update error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    /**
     * Atomically commits an online order completion into a normal POS Sale in ONE Firestore WriteBatch:
     * - `sales/{saleId}` and `sale_items/{itemId}`
     * - updated `products/{productId}` stock and `public_catalog/{productId}` mirrors
     * - for Credit: `customers/{customerId}`, `ledger_entries/{ledgerId}`, and `customers/{customerId}/public_ledger/{ledgerId}`
     * - `orders/{orderId}` and `order_refs/{refId}` status/payment updates (preserving existing field names)
     * - `customer_accounts/{customerId}.completedOrderCount` increment (guarded against duplicate completion)
     */
    suspend fun commitOnlineOrderCompletionAtomically(
        plan: com.example.util.OnlineOrderCompletionPlan,
        catalogMirrorProducts: List<Product> = emptyList()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        return try {
            // Extra server/cache idempotency guard: if this deterministic saleId already exists in Firestore,
            // do not double-deduct stock or double-increment completedOrderCount.
            val saleDocRef = firestore.collection("sales").document(plan.sale.id)
            val existingCloudSale = runCatching { saleDocRef.get().await() }.getOrNull()
            if (existingCloudSale != null && existingCloudSale.exists()) {
                val orderUpdates = mapOf<String, Any>(
                    "status" to "COMPLETED",
                    "paymentStatus" to plan.orderPaymentStatus,
                    "paymentMode" to plan.orderPaymentMode,
                    "updatedAt" to plan.completedAtMs
                )
                val repairBatch = firestore.batch()
                repairBatch.set(
                    firestore.collection("orders").document(plan.order.id),
                    orderUpdates,
                    SetOptions.merge()
                )
                if (plan.orderRefId.isNotBlank()) {
                    repairBatch.set(
                        firestore.collection("order_refs").document(plan.orderRefId),
                        orderUpdates,
                        SetOptions.merge()
                    )
                }
                repairBatch.commit().await()
                return Result.success(Unit)
            }

            val batch = firestore.batch()

            // 1. Sale
            batch.set(
                saleDocRef,
                saleToMap(plan.sale),
                SetOptions.merge()
            )

            // 2. Sale Items
            for (item in plan.saleItems) {
                batch.set(
                    firestore.collection("sale_items").document(item.id),
                    saleItemToMap(item),
                    SetOptions.merge()
                )
            }

            // 3. Deducted Product stock
            for (product in plan.updatedProducts) {
                batch.set(
                    firestore.collection("products").document(product.id),
                    productToMap(product),
                    SetOptions.merge()
                )
            }

            // 4. Public catalog stock mirror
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

            // 5. Credit Khata customer balance + ledger_entries + public_ledger mirror
            if (plan.updatedCustomer != null) {
                batch.set(
                    firestore.collection("customers").document(plan.updatedCustomer.id),
                    customerToMap(plan.updatedCustomer),
                    SetOptions.merge()
                )
            }
            if (plan.ledgerEntry != null) {
                val ledgerMap = ledgerEntryToMap(plan.ledgerEntry)
                batch.set(
                    firestore.collection("ledger_entries").document(plan.ledgerEntry.id),
                    ledgerMap,
                    SetOptions.merge()
                )
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(plan.ledgerEntry)) {
                    batch.set(
                        firestore.collection("customers")
                            .document(plan.ledgerEntry.partyId)
                            .collection("public_ledger")
                            .document(plan.ledgerEntry.id),
                        ledgerMap,
                        SetOptions.merge()
                    )
                }
            }

            // 6. Order & order_refs status update (preserving existing field names)
            val orderUpdates = mapOf<String, Any>(
                "status" to "COMPLETED",
                "paymentStatus" to plan.orderPaymentStatus,
                "paymentMode" to plan.orderPaymentMode,
                "updatedAt" to plan.completedAtMs
            )
            batch.set(
                firestore.collection("orders").document(plan.order.id),
                orderUpdates,
                SetOptions.merge()
            )
            if (plan.orderRefId.isNotBlank()) {
                batch.set(
                    firestore.collection("order_refs").document(plan.orderRefId),
                    orderUpdates,
                    SetOptions.merge()
                )
            }

            // 7. Customer account completedOrderCount increment
            if (plan.shouldIncrementCompletedOrderCount && plan.order.customerId.isNotBlank()) {
                batch.set(
                    firestore.collection("customer_accounts").document(plan.order.customerId),
                    mapOf(
                        "completedOrderCount" to FieldValue.increment(1L),
                        "updatedAt" to plan.completedAtMs
                    ),
                    SetOptions.merge()
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Atomic online order completion error", e)
            DataSyncManager.recordError("Online order completion error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Push product error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    // Batch push pending/seeded Products + eligible public_catalog mirrors (max 400 writes per batch)
    suspend fun pushProductsBatch(
        products: List<Product>,
        catalogMirrorIds: Set<String>
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized or user not signed in"))
        val validProducts = products.filter { it.id.isNotBlank() }
        if (validProducts.isEmpty()) return Result.success(Unit)
        return try {
            var batch = firestore.batch()
            var opsInBatch = 0
            var bytesInBatch = 0
            val productsCol = firestore.collection("products")
            val catalogCol = firestore.collection(com.example.util.OnlineCatalogPublisher.COLLECTION_PUBLIC_CATALOG)

            suspend fun flushIfNeeded(neededOps: Int, neededBytes: Int) {
                if (opsInBatch > 0 && (
                        opsInBatch + neededOps > com.example.util.OnlineCatalogPublisher.BATCH_SIZE ||
                            bytesInBatch + neededBytes > com.example.util.OnlineCatalogPublisher.MAX_BATCH_PAYLOAD_BYTES
                        )
                ) {
                    batch.commit().await()
                    batch = firestore.batch()
                    opsInBatch = 0
                    bytesInBatch = 0
                }
            }

            for (product in validProducts) {
                val mirror = product.id in catalogMirrorIds
                val neededOps = if (mirror) 2 else 1
                val productBytes = 1_024 + product.imageUri.length
                val mirrorBytes = if (mirror) com.example.util.OnlineCatalogPublisher.estimateCatalogPayloadBytes(product) else 0
                val neededBytes = productBytes + mirrorBytes
                flushIfNeeded(neededOps, neededBytes)

                batch.set(productsCol.document(product.id), productToMap(product), SetOptions.merge())
                opsInBatch++
                bytesInBatch += productBytes
                if (mirror) {
                    batch.set(
                        catalogCol.document(product.id),
                        com.example.util.OnlineCatalogPublisher.toPublicCatalogMap(
                            product = product,
                            updatedAtValue = FieldValue.serverTimestamp()
                        )
                    )
                    opsInBatch++
                    bytesInBatch += mirrorBytes
                }
            }
            if (opsInBatch > 0) {
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Batch push products error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Catalog stock batch mirror error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    // Delete Product + its public_catalog mirror in the same Firestore WriteBatch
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
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Delete product error: ${e.message}")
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
            DataSyncManager.recordError("Push batch error: ${e.message}")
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
            DataSyncManager.recordError("Delete batch error: ${e.message}")
            Result.failure(e)
        }
    }

    // Push local Sale
    suspend fun pushSale(sale: Sale, items: List<SaleItem>): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val saleMap = saleToMap(sale)
            firestore.collection("sales").document(sale.id).set(saleMap, SetOptions.merge()).await()

            for (item in items) {
                val itemMap = saleItemToMap(item)
                firestore.collection("sale_items").document(item.id).set(itemMap, SetOptions.merge()).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Push sale error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    /**
     * Atomically commits a completed sale, all its sale_items, stock deductions on products,
     * and (for Credit sales with dueAmount > 0) the updated customer Khata balance + ledger entry
     * in a single Firestore WriteBatch. If any operation fails, nothing is committed.
     */
    suspend fun commitSaleAtomically(
        sale: Sale,
        items: List<SaleItem>,
        updatedProducts: List<Product>,
        updatedCustomer: Customer?,
        ledgerEntry: LedgerEntry?,
        catalogMirrorProducts: List<Product> = emptyList()
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()

            batch.set(
                firestore.collection("sales").document(sale.id),
                saleToMap(sale),
                SetOptions.merge()
            )

            for (item in items) {
                batch.set(
                    firestore.collection("sale_items").document(item.id),
                    saleItemToMap(item),
                    SetOptions.merge()
                )
            }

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
            }

            if (ledgerEntry != null) {
                val ledgerMap = ledgerEntryToMap(ledgerEntry)
                batch.set(
                    firestore.collection("ledger_entries").document(ledgerEntry.id),
                    ledgerMap,
                    SetOptions.merge()
                )
                if (com.example.util.KhataLinkHelper.isCustomerLedgerEntry(ledgerEntry)) {
                    batch.set(
                        firestore.collection("customers")
                            .document(ledgerEntry.partyId)
                            .collection("public_ledger")
                            .document(ledgerEntry.id),
                        ledgerMap,
                        SetOptions.merge()
                    )
                }
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Atomic sale commit error: ${e.message}", e.stackTraceToString())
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
                }
            }

            val deleteChunks = refsToDelete.chunked(380)
            if (deleteChunks.isEmpty()) {
                if (updatedCustomer != null) {
                    firestore.collection("customers")
                        .document(updatedCustomer.id)
                        .set(customerToMap(updatedCustomer), SetOptions.merge())
                        .await()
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
                    }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Delete sale error: ${e.message}")
            Result.failure(e)
        }
    }

    // Stream SaleReturns from Firestore
    fun streamSaleReturns(): Flow<List<SaleReturn>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("sales_returns").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "streamSaleReturns listener error: ${error.message}")
                return@addSnapshotListener
            }
            val list = snapshot?.documents?.mapNotNull { doc ->
                try {
                    val data = doc.data ?: return@mapNotNull null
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
            }.orEmpty()
            trySend(list)
        }
        awaitClose { listener.remove() }
    }

    // Stream ReturnItems from Firestore
    fun streamReturnItems(): Flow<List<ReturnItem>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("return_items").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "streamReturnItems listener error: ${error.message}")
                return@addSnapshotListener
            }
            val list = snapshot?.documents?.mapNotNull { doc ->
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
            }.orEmpty()
            trySend(list)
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
            DataSyncManager.recordError("Push sale return error: ${e.message}")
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
                }
            }

            val deleteChunks = refsToDelete.chunked(380)
            if (deleteChunks.isEmpty()) {
                if (updatedCustomer != null) {
                    firestore.collection("customers")
                        .document(updatedCustomer.id)
                        .set(customerToMap(updatedCustomer), SetOptions.merge())
                        .await()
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
                    }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Delete sale return error: ${e.message}")
            Result.failure(e)
        }
    }

    // Push local Customer
    suspend fun pushCustomer(customer: Customer): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val map = customerToMap(customer)
            firestore.collection("customers").document(customer.id).set(map, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Push customer error: ${e.message}", e.stackTraceToString())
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

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Save customer/shareLink error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Delete customer error: ${e.message}")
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
                ledgerMap,
                SetOptions.merge()
            )
            batch.set(
                firestore.collection("customers").document(updatedCustomer.id),
                customerToMap(updatedCustomer),
                SetOptions.merge()
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Approve payment claim error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Reject payment claim error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Push supplier error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Delete supplier error: ${e.message}")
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
            DataSyncManager.recordError("Push purchase error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Delete purchase error: ${e.message}")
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
            DataSyncManager.recordError("Push expense error: ${e.message}", e.stackTraceToString())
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
    suspend fun pushLedgerEntry(entry: LedgerEntry): Result<Unit> {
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
                    map,
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Push ledger entry error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    /**
     * Atomically updates customer balance, writes `ledger_entries/{id}`, and mirrors
     * `customers/{id}/public_ledger/{id}` in a single Firestore WriteBatch.
     */
    suspend fun commitCustomerLedgerAndBalanceAtomically(
        updatedCustomer: Customer,
        entry: LedgerEntry
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val batch = firestore.batch()
            batch.set(
                firestore.collection("customers").document(updatedCustomer.id),
                customerToMap(updatedCustomer),
                SetOptions.merge()
            )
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
                    ledgerMap,
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Atomic customer ledger commit error: ${e.message}", e.stackTraceToString())
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a ledger entry, removes its `public_ledger` mirror (if customer),
     * and updates the customer's balance in a single Firestore WriteBatch.
     */
    suspend fun deleteLedgerEntryAtomically(
        entry: LedgerEntry,
        updatedCustomer: Customer?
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
            }
            if (updatedCustomer != null) {
                batch.set(
                    firestore.collection("customers").document(updatedCustomer.id),
                    customerToMap(updatedCustomer),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            DataSyncManager.recordError("Delete ledger entry error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Push stock out error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Atomic stock-out commit error: ${e.message}", e.stackTraceToString())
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
            DataSyncManager.recordError("Atomic undo stock-out error: ${e.message}", e.stackTraceToString())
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
        homeDeliveryEnabled: Boolean
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(Exception("Firestore not initialized"))
        return try {
            val cleanUpiVpa = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(upiId)
            val map = mapOf(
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
            // Primary canonical document (`store_settings/main_store_profile`)
            firestore.collection("store_settings")
                .document("main_store_profile")
                .set(map, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Store settings snapshot listener error: ${error.message}")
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

                val profile = StoreSettingsProfile(
                    storeName = firstNonBlank(listOf("storeName", "store_name", "shopName", "shop_name", "name")),
                    storeNameBn = resolvedStoreNameBn,
                    address = firstNonBlank(listOf("address", "storeAddress", "store_address", "shopAddress", "shop_address")),
                    phone = firstNonBlank(listOf("phone", "storePhone", "store_phone", "shopPhone", "shop_phone", "mobile", "phoneNumber", "phone_number")),
                    upiVpa = resolvedUpiVpa
                )
                trySend(profile)
            }

        awaitClose { listener.remove() }
    }

    /**
     * Copies past customer ledger entries into each customer's individual
     * `customers/{customerId}/public_ledger/{entryId}` subcollection in safe batches (max 400 ops).
     * Original ledger_entries documents remain completely untouched.
     */
    suspend fun backfillPublicKhataHistory(entries: List<LedgerEntry>): Result<BackfillResult> {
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
                    val payload = ledgerEntryToMap(entry) + mapOf(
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
            DataSyncManager.recordError("Backfill failed: ${e.message}", e.stackTraceToString())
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
                    photosFailedCount = 0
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
                    photosFailedCount = failedPhotoCount
                )
            )
        } catch (e: Exception) {
            DataSyncManager.recordError("Publish online catalog failed: ${e.message}", e.stackTraceToString())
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
            val payload = mapOf(
                "id" to backupId,
                "storeName" to storeName,
                "accountEmail" to accountEmail,
                "folderName" to folderName,
                "createdAt" to now,
                "sizeBytes" to payloadJson.toByteArray(Charsets.UTF_8).size.toLong(),
                "payloadJson" to payloadJson
            )
            firestore.collection("cloud_backups").document(backupId).set(payload, SetOptions.merge()).await()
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
            val list = snap.documents.mapNotNull { doc ->
                val json = doc.getString("payloadJson") ?: return@mapNotNull null
                CloudBackupSnapshotInfo(
                    id = doc.id,
                    storeName = doc.getString("storeName") ?: "Store Backup",
                    accountEmail = doc.getString("accountEmail") ?: "",
                    folderName = doc.getString("folderName") ?: "Amar Dukan Backups",
                    createdAt = doc.getLong("createdAt") ?: 0L,
                    sizeBytes = doc.getLong("sizeBytes") ?: json.length.toLong(),
                    payloadJson = json
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Document to Entity Converters
    private fun docToProduct(doc: DocumentSnapshot): Product? {
        val id = doc.id
        val data = doc.data ?: return null

        return Product(
            id = id,
            nameEn = data["nameEn"]?.toString() ?: "",
            nameBn = data["nameBn"]?.toString() ?: "",
            category = data["category"]?.toString() ?: "",
            unitType = data["unitType"]?.toString() ?: "piece",
            costPrice = (data["costPrice"] as? Number)?.toDouble() ?: 0.0,
            sellingPrice = (data["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
            currentStock = (data["currentStock"] as? Number)?.toDouble() ?: 0.0, // Stock is decimal!
            lowStockThreshold = (data["lowStockThreshold"] as? Number)?.toDouble() ?: 5.0,
            barcode = data["barcode"]?.toString() ?: "",
            secondaryUnitType = data["secondaryUnitType"]?.toString() ?: "",
            secondaryUnitRatio = (data["secondaryUnitRatio"] as? Number)?.toDouble() ?: 0.0,
            imageUri = listOf("imageUri", "imageUrl", "photoUri", "photoUrl", "image")
                .firstNotNullOfOrNull { key ->
                    data[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                } ?: "",
            expiryDate = data["expiryDate"]?.toString() ?: "",
            wholesalePrice = (data["wholesalePrice"] as? Number)?.toDouble() ?: 0.0,
            wholesaleMinQty = (data["wholesaleMinQty"] as? Number)?.toDouble() ?: 0.0,
            piecesPerBox = (data["piecesPerBox"] as? Number)?.toInt() ?: 0,
            boxPrice = (data["boxPrice"] as? Number)?.toDouble() ?: 0.0,
            boxMrp = (data["boxMrp"] as? Number)?.toDouble() ?: 0.0,
            mrp = (data["mrp"] as? Number)?.toDouble() ?: 0.0,
            barcodeVariantsJson = data["barcodeVariantsJson"]?.toString() ?: "[]",
            isOnlineVisible = data["isOnlineVisible"] as? Boolean ?: true,
            onlineMinOrderQty = (data["onlineMinOrderQty"] as? Number)?.toDouble() ?: 1.0,
            onlineMaxOrderQty = (data["onlineMaxOrderQty"] as? Number)?.toDouble() ?: 50.0,
            bulkUnitType = data["bulkUnitType"]?.toString() ?: "",
            bulkQuantity = (data["bulkQuantity"] as? Number)?.toDouble() ?: 0.0,
            bulkPrice = (data["bulkPrice"] as? Number)?.toDouble() ?: 0.0,
            needsSync = false
        )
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
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            dueDate = data["dueDate"]?.toString() ?: "",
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

    private fun saleToMap(sale: Sale): Map<String, Any?> = mapOf(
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
        "staffId" to sale.staffId,
        "staffName" to sale.staffName,
        "dueDate" to sale.dueDate
    )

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
            items = parsedItems,
            totalAmount = total,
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
            longitude = lng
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Employees snapshot error: ${error.message}")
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Attendance snapshot error: ${error.message}")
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryDues snapshot error: ${error.message}")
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "SalaryPayments snapshot error: ${error.message}")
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
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "EmployeeAdvances snapshot error: ${error.message}")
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

    companion object {
        private const val TAG = "AmarDukanFirestore"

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
