package com.example.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentModeOption
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.util.BillDiscountType
import com.example.util.OnlineOrderCompletionPlan
import com.example.util.OnlineOrderSaleHelper
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class OnlineOrderCompletionResult(
    val sale: Sale,
    val items: List<SaleItem>,
    val alreadyCompleted: Boolean,
    val totalCost: Double,
    val grossProfit: Double
)

fun interface OnlineOrderCloudBatchCommitter {
    suspend fun commit(
        plan: OnlineOrderCompletionPlan,
        catalogMirrorProducts: List<Product>
    ): Result<Unit>
}

/**
 * Local transactional persistence abstraction for [OnlineOrderCompletionProcessor].
 * Production uses [RoomOnlineOrderLocalStore] backed by Room `withTransaction`.
 */
interface OnlineOrderLocalStore {
    suspend fun getSaleById(saleId: String): Sale?
    suspend fun getItemsForSaleSync(saleId: String): List<SaleItem>
    suspend fun getProductById(productId: String): Product?
    suspend fun getCustomerById(customerId: String): Customer?
    suspend fun getLedgerEntriesForPartySync(partyId: String): List<LedgerEntry>
    suspend fun commitPlanLocally(plan: OnlineOrderCompletionPlan)
    suspend fun markPlanSynced(plan: OnlineOrderCompletionPlan)
    suspend fun rollbackPlanLocally(plan: OnlineOrderCompletionPlan)
}

class RoomOnlineOrderLocalStore(
    private val database: AppDatabase
) : OnlineOrderLocalStore {

    override suspend fun getSaleById(saleId: String): Sale? =
        database.saleDao().getSaleById(saleId)

    override suspend fun getItemsForSaleSync(saleId: String): List<SaleItem> =
        database.saleItemDao().getItemsForSaleSync(saleId)

    override suspend fun getProductById(productId: String): Product? =
        database.productDao().getProductById(productId)

    override suspend fun getCustomerById(customerId: String): Customer? =
        database.customerDao().getCustomerById(customerId)

    override suspend fun getLedgerEntriesForPartySync(partyId: String): List<LedgerEntry> =
        database.ledgerDao().getEntriesForPartySync(partyId)

    override suspend fun commitPlanLocally(plan: OnlineOrderCompletionPlan) {
        database.withTransaction {
            database.saleDao().insertSale(plan.sale)
            database.saleItemDao().insertSaleItems(plan.saleItems)
            for (prod in plan.updatedProducts) {
                database.productDao().insertProduct(prod)
            }
            for (entry in plan.allLedgerEntries) {
                database.ledgerDao().insertLedgerEntry(entry)
            }
            if (plan.updatedCustomer != null) {
                database.customerDao().insertCustomer(plan.updatedCustomer)
            }
        }
    }

    override suspend fun markPlanSynced(plan: OnlineOrderCompletionPlan) {
        database.withTransaction {
            database.saleDao().insertSale(plan.sale.copy(needsSync = false))
            for (prod in plan.updatedProducts) {
                database.productDao().insertProduct(prod.copy(needsSync = false))
            }
            for (entry in plan.allLedgerEntries) {
                database.ledgerDao().insertLedgerEntry(entry.copy(needsSync = false))
            }
            if (plan.updatedCustomer != null) {
                database.customerDao().insertCustomer(plan.updatedCustomer.copy(needsSync = false))
            }
        }
    }

    override suspend fun rollbackPlanLocally(plan: OnlineOrderCompletionPlan) {
        database.withTransaction {
            database.saleDao().deleteSaleById(plan.sale.id)
            database.saleItemDao().deleteItemsForSale(plan.sale.id)
            for (origProd in plan.originalProducts) {
                database.productDao().insertProduct(origProd)
            }
            for (entry in plan.allLedgerEntries) {
                database.ledgerDao().deleteLedgerEntryById(entry.id)
            }
            if (plan.originalCustomer != null) {
                database.customerDao().insertCustomer(plan.originalCustomer)
            }
        }
    }
}

/**
 * Coordinates idempotent, atomic completion of an [OnlineOrder] into a normal POS [Sale]:
 * 1. Deduplicates double taps / concurrent retries by deterministic order ID (`online_sale_<orderId>`).
 * 2. Commits Sale, SaleItems, base-unit stock deductions, and (for Credit) LedgerEntry + Customer
 *    balance in a single local transaction.
 * 3. Commits Sale, SaleItems, Products, public_catalog mirror, Credit LedgerEntry + public_ledger mirror,
 *    Customer balance, `orders/{orderId}`, `order_refs/{refId}`, and `customer_accounts.completedOrderCount`
 *    in ONE atomic cloud WriteBatch.
 * 4. Rolls back the local transaction if the cloud batch fails so no partial state is left behind.
 */
class OnlineOrderCompletionProcessor(
    private val localStore: OnlineOrderLocalStore,
    private val cloudBatchCommitter: OnlineOrderCloudBatchCommitter,
    private val shouldMirrorStockChange: (productId: String, oldStock: Double, newStock: Double, nowMs: Long) -> Boolean = { _, _, _, _ -> true },
    private val onCatalogSynced: (productIds: List<String>, syncedAtMs: Long) -> Unit = { _, _ -> },
    private val onPendingSyncCountChanged: suspend () -> Unit = {}
) {
    constructor(
        database: AppDatabase,
        cloudBatchCommitter: OnlineOrderCloudBatchCommitter,
        shouldMirrorStockChange: (productId: String, oldStock: Double, newStock: Double, nowMs: Long) -> Boolean = { _, _, _, _ -> true },
        onCatalogSynced: (productIds: List<String>, syncedAtMs: Long) -> Unit = { _, _ -> },
        onPendingSyncCountChanged: suspend () -> Unit = {}
    ) : this(
        localStore = RoomOnlineOrderLocalStore(database),
        cloudBatchCommitter = cloudBatchCommitter,
        shouldMirrorStockChange = shouldMirrorStockChange,
        onCatalogSynced = onCatalogSynced,
        onPendingSyncCountChanged = onPendingSyncCountChanged
    )

    private val inFlightOrderIds = ConcurrentHashMap.newKeySet<String>()

    suspend fun completeOrder(
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        staffName: String = "",
        nowMs: Long = System.currentTimeMillis(),
        discountType: BillDiscountType = BillDiscountType.AMOUNT,
        discountValue: Double = 0.0,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        roundOffPaise: Long = 0L,
        receivedAmountPaise: Long? = null,
        dueAmountPaise: Long? = null,
        khataDepositPaise: Long = 0L,
        discountReason: String = "",
        discountApprovedBy: String = "",
        utrLast4: String = "",
        discountPaiseOverride: Long? = null,
        deliveryChargePaise: Long = 0L,
        deliveryChargeWaiveReason: String = "",
        staffId: String = ""
    ): Result<OnlineOrderCompletionResult> = withContext(Dispatchers.IO) {
        val cleanOrderId = order.id.trim()
        if (cleanOrderId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Order ID is missing."))
        }
        if (OnlineOrderSaleHelper.isCompletedStatus(order.status)) {
            return@withContext Result.failure(
                IllegalStateException("Order #${order.orderNumber.ifBlank { cleanOrderId }} is already completed.")
            )
        }
        if (OnlineOrderSaleHelper.isCancelledOrRejectedStatus(order.status)) {
            return@withContext Result.failure(
                IllegalStateException("Cancelled or rejected orders cannot be completed.")
            )
        }

        val saleId = OnlineOrderSaleHelper.deterministicSaleId(cleanOrderId)

        if (!inFlightOrderIds.add(cleanOrderId)) {
            val existingSale = localStore.getSaleById(saleId)
            if (existingSale != null && !existingSale.isHeld) {
                val existingItems = localStore.getItemsForSaleSync(saleId)
                val cost = existingItems.sumOf { it.totalCost }
                return@withContext Result.success(
                    OnlineOrderCompletionResult(
                        sale = existingSale,
                        items = existingItems,
                        alreadyCompleted = true,
                        totalCost = cost,
                        grossProfit = existingSale.finalAmount - cost
                    )
                )
            }
            return@withContext Result.failure(
                IllegalStateException("Order #${order.orderNumber.ifBlank { cleanOrderId }} is already being completed.")
            )
        }

        try {
            // 1. Idempotency check by deterministic order-linked saleId
            val existingSale = localStore.getSaleById(saleId)
            if (existingSale != null && !existingSale.isHeld) {
                val existingItems = localStore.getItemsForSaleSync(saleId)
                val cost = existingItems.sumOf { it.totalCost }
                return@withContext Result.success(
                    OnlineOrderCompletionResult(
                        sale = existingSale,
                        items = existingItems,
                        alreadyCompleted = true,
                        totalCost = cost,
                        grossProfit = existingSale.finalAmount - cost
                    )
                )
            }

            // 2. Load fresh local products & customer ledger entries
            val productMap = linkedMapOf<String, Product>()
            for (item in order.items) {
                if (item.productId.isNotBlank() && item.productId !in productMap) {
                    localStore.getProductById(item.productId)?.let { prod ->
                        productMap[prod.id] = prod
                    }
                }
            }

            val resolvedCustomer = if (selectedCustomer != null) {
                localStore.getCustomerById(selectedCustomer.id) ?: selectedCustomer
            } else {
                null
            }

            val existingCustomerLedger = if (resolvedCustomer != null) {
                localStore.getLedgerEntriesForPartySync(resolvedCustomer.id)
            } else {
                emptyList()
            }

            // 3. Build validated completion plan
            val planResult = OnlineOrderSaleHelper.buildCompletionPlan(
                order = order,
                paymentMode = paymentMode,
                selectedCustomer = resolvedCustomer,
                existingProductsMap = productMap,
                existingCustomerLedgerEntries = existingCustomerLedger,
                staffName = staffName,
                nowMs = nowMs,
                discountType = discountType,
                discountValue = discountValue,
                configuredPaymentModes = configuredPaymentModes,
                roundOffPaise = roundOffPaise,
                receivedAmountPaise = receivedAmountPaise,
                dueAmountPaise = dueAmountPaise,
                khataDepositPaise = khataDepositPaise,
                discountReason = discountReason,
                discountApprovedBy = discountApprovedBy,
                utrLast4 = utrLast4,
                discountPaiseOverride = discountPaiseOverride,
                deliveryChargePaise = deliveryChargePaise,
                deliveryChargeWaiveReason = deliveryChargeWaiveReason,
                staffId = staffId
            )
            val plan = planResult.getOrElse { err ->
                return@withContext Result.failure(err)
            }

            // 4. Atomic local transaction
            try {
                localStore.commitPlanLocally(plan)
            } catch (e: Exception) {
                runCatching { Log.e(TAG, "Local transaction failed for online order $cleanOrderId", e) }
                return@withContext Result.failure(e)
            }

            onPendingSyncCountChanged()

            // 5. Single atomic cloud WriteBatch (sale, sale_items, stock, public_catalog, credit ledger + public_ledger, orders, order_refs, completedOrderCount)
            val originalsById = plan.originalProducts.associateBy { it.id }
            val catalogMirrorProducts = plan.updatedProducts.filter { newP ->
                val orig = originalsById[newP.id]
                orig != null && shouldMirrorStockChange(newP.id, orig.currentStock, newP.currentStock, nowMs)
            }

            val cloudResult = cloudBatchCommitter.commit(plan, catalogMirrorProducts)
            if (cloudResult.isFailure) {
                rollbackLocalTransaction(plan)
                onPendingSyncCountChanged()
                return@withContext Result.failure(
                    cloudResult.exceptionOrNull()
                        ?: Exception("Failed to complete order in cloud. No changes were saved.")
                )
            }

            // 6. Mark local rows synced
            localStore.markPlanSynced(plan)
            if (catalogMirrorProducts.isNotEmpty()) {
                onCatalogSynced(catalogMirrorProducts.map { it.id }, nowMs)
            }
            onPendingSyncCountChanged()

            Result.success(
                OnlineOrderCompletionResult(
                    sale = plan.sale.copy(needsSync = false),
                    items = plan.saleItems,
                    alreadyCompleted = false,
                    totalCost = plan.totalCost,
                    grossProfit = plan.grossProfit
                )
            )
        } finally {
            inFlightOrderIds.remove(cleanOrderId)
        }
    }

    private suspend fun rollbackLocalTransaction(plan: OnlineOrderCompletionPlan) {
        try {
            localStore.rollbackPlanLocally(plan)
        } catch (e: Exception) {
            runCatching { Log.e(TAG, "Rollback failed for online order sale ${plan.sale.id}", e) }
        }
    }

    companion object {
        private const val TAG = "OnlineOrderCompletion"
    }
}
