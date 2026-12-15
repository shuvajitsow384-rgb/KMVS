package com.example.data.sync

import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.util.ProductPriceUpdate
import com.example.util.SupplierPurchaseLedgerRepairer
import com.example.utils.LedgerCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class PurchaseStockDelta(
    val productId: String,
    val previousProduct: Product,
    val updatedProduct: Product
)

data class PurchaseSaveOutcome(
    val purchase: Purchase,
    val items: List<PurchaseItem>,
    val stockDeltas: List<PurchaseStockDelta>,
    val updatedProducts: List<Product>,
    val createdBatches: List<ProductBatch>,
    val ledgerEntries: List<LedgerEntry>,
    val updatedSupplier: Supplier?,
    val alreadySaved: Boolean = false,
    val roomTxMs: Long = 0L,
    val totalMs: Long = 0L
)

interface PurchaseSaveLocalStore {
    suspend fun getPurchaseById(purchaseId: String): Purchase?
    suspend fun getProductsByIds(productIds: List<String>): List<Product>
    suspend fun getSupplierById(supplierId: String): Supplier?
    suspend fun getLedgerEntriesForParty(supplierId: String): List<LedgerEntry>
    suspend fun insertPurchase(purchase: Purchase)
    suspend fun insertPurchaseItems(items: List<PurchaseItem>)
    suspend fun insertProducts(products: List<Product>)
    suspend fun insertBatches(batches: List<ProductBatch>)
    suspend fun insertLedgerEntries(entries: List<LedgerEntry>)
    suspend fun insertSupplier(supplier: Supplier)
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

/**
 * Atomic, non-UI-dependent double-tap guard used by ViewModels and tests.
 * Uses [AtomicBoolean.compareAndSet] so rapid concurrent taps on the same frame
 * cannot enter the save flow twice.
 */
class PurchaseSaveGuard {
    private val inFlight = AtomicBoolean(false)
    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    fun tryAcquire(): Boolean {
        if (!inFlight.compareAndSet(false, true)) return false
        _isSaving.value = true
        return true
    }

    fun release() {
        _isSaving.value = false
        inFlight.set(false)
    }
}

/**
 * Performs all local Supplier Purchase Bill writes in ONE atomic Room transaction
 * with idempotency by [Purchase.id], zero Firestore calls, and sub-millisecond timing metrics.
 */
object PurchaseSaveCoordinator {

    suspend fun savePurchaseAtomically(
        local: PurchaseSaveLocalStore,
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, ProductPriceUpdate> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): PurchaseSaveOutcome {
        val totalStartNs = System.nanoTime()
        val cleanPurchaseId = purchase.id.trim()
        require(cleanPurchaseId.isNotBlank()) { "Purchase bill ID must not be blank" }

        val localPurchase = purchase.copy(
            id = cleanPurchaseId,
            needsSync = true
        )
        val normalizedItems = items.mapIndexed { idx, item ->
            item.copy(
                id = item.id.trim().ifBlank { "${cleanPurchaseId}_item_${idx + 1}" },
                purchaseId = cleanPurchaseId
            )
        }

        val txStartNs = System.nanoTime()
        val txOutcome = local.runInTransaction {
            // Idempotency guard: if this exact bill ID already exists in Room,
            // never duplicate stock increases, batches, ledger entries, or supplier balance.
            val existingPurchase = local.getPurchaseById(cleanPurchaseId)
            if (existingPurchase != null) {
                return@runInTransaction PurchaseSaveOutcome(
                    purchase = existingPurchase,
                    items = normalizedItems,
                    stockDeltas = emptyList(),
                    updatedProducts = emptyList(),
                    createdBatches = emptyList(),
                    ledgerEntries = emptyList(),
                    updatedSupplier = null,
                    alreadySaved = true
                )
            }

            // 1. Batch-load all referenced products in ONE query
            val distinctProductIds = normalizedItems
                .map { it.productId.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val originalProductsById = if (distinctProductIds.isNotEmpty()) {
                local.getProductsByIds(distinctProductIds).associateBy { it.id }
            } else {
                emptyMap()
            }
            val workingProductsById = LinkedHashMap<String, Product>(originalProductsById)
            val createdBatches = mutableListOf<ProductBatch>()

            for ((idx, item) in normalizedItems.withIndex()) {
                val pid = item.productId.trim()
                val priceUpdate = priceUpdates[pid]
                val currentProd = if (pid.isNotEmpty()) workingProductsById[pid] else null

                val resolvedExpiry = priceUpdate?.expiryDate?.trim()?.takeIf { it.isNotBlank() }
                    ?: item.expiryDate.trim().takeIf { it.isNotBlank() }
                    ?: ""

                if (currentProd != null) {
                    val newStock = currentProd.currentStock + item.quantity
                    val updatedMrp = priceUpdate?.newMrp?.takeIf { it > 0.0 } ?: currentProd.mrp
                    val updatedSellingPrice = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 } ?: currentProd.sellingPrice
                    val updatedExpiry = resolvedExpiry.ifBlank { currentProd.expiryDate }
                    val updatedProd = currentProd.copy(
                        currentStock = newStock,
                        costPrice = if (item.unitCost > 0.0) item.unitCost else currentProd.costPrice,
                        mrp = updatedMrp,
                        sellingPrice = updatedSellingPrice,
                        expiryDate = updatedExpiry,
                        needsSync = true
                    )
                    workingProductsById[pid] = updatedProd
                }

                // Batch / expiry row with deterministic ID tied to purchase + item (idempotent)
                val mfgDateClean = priceUpdate?.mfgDate?.trim().orEmpty()
                if (item.batchNumber.isNotBlank() || mfgDateClean.isNotBlank() || resolvedExpiry.isNotBlank()) {
                    val resolvedBatchNo = item.batchNumber.trim().ifBlank {
                        "BATCH-${cleanPurchaseId.takeLast(6)}-${idx + 1}"
                    }
                    val finalSelling = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 }
                        ?: workingProductsById[pid]?.sellingPrice
                        ?: 0.0
                    createdBatches.add(
                        ProductBatch(
                            id = "batch_${cleanPurchaseId}_${item.id}",
                            productId = pid,
                            batchNumber = resolvedBatchNo,
                            expiryDate = resolvedExpiry,
                            costPrice = item.unitCost,
                            sellingPrice = finalSelling,
                            quantity = item.quantity,
                            mfgDate = mfgDateClean,
                            needsSync = true
                        )
                    )
                }
            }

            val stockDeltas = mutableListOf<PurchaseStockDelta>()
            val updatedProducts = mutableListOf<Product>()
            for ((pid, original) in originalProductsById) {
                val updated = workingProductsById[pid] ?: continue
                if (updated != original) {
                    stockDeltas.add(
                        PurchaseStockDelta(
                            productId = pid,
                            previousProduct = original,
                            updatedProduct = updated
                        )
                    )
                    updatedProducts.add(updated)
                }
            }

            // 2. Write Purchase, PurchaseItems, updated Products, and ProductBatches
            local.insertPurchase(localPurchase)
            if (normalizedItems.isNotEmpty()) {
                local.insertPurchaseItems(normalizedItems)
            }
            if (updatedProducts.isNotEmpty()) {
                local.insertProducts(updatedProducts)
            }
            if (createdBatches.isNotEmpty()) {
                local.insertBatches(createdBatches)
            }

            // 3. Supplier ledger double-entry + recalculated payable balance (includes delivery charges in totalAmount)
            var ledgerEntries: List<LedgerEntry> = emptyList()
            var updatedSupplier: Supplier? = null
            if (localPurchase.supplierId.isNotBlank()) {
                val supplier = local.getSupplierById(localPurchase.supplierId)
                if (supplier != null) {
                    ledgerEntries = SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(
                        purchase = localPurchase,
                        supplier = supplier
                    )
                    if (ledgerEntries.isNotEmpty()) {
                        local.insertLedgerEntries(ledgerEntries)
                    }
                    val allEntries = local.getLedgerEntriesForParty(supplier.id)
                    val newBal = LedgerCalculator.calculateSupplierBalance(supplier.id, allEntries)
                    val supWithBal = supplier.copy(
                        balance = newBal,
                        needsSync = true
                    )
                    local.insertSupplier(supWithBal)
                    updatedSupplier = supWithBal
                }
            }

            PurchaseSaveOutcome(
                purchase = localPurchase,
                items = normalizedItems,
                stockDeltas = stockDeltas,
                updatedProducts = updatedProducts,
                createdBatches = createdBatches,
                ledgerEntries = ledgerEntries,
                updatedSupplier = updatedSupplier,
                alreadySaved = false
            )
        }
        val txEndNs = System.nanoTime()
        val roomTxMs = (txEndNs - txStartNs) / 1_000_000L
        val totalMs = (txEndNs - totalStartNs) / 1_000_000L

        return txOutcome.copy(
            roomTxMs = roomTxMs,
            totalMs = totalMs
        )
    }
}
