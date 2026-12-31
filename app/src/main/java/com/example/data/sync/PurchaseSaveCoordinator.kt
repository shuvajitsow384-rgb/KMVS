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
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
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

data class PurchaseUpdateOutcome(
    val purchase: Purchase,
    val items: List<PurchaseItem>,
    val stockDeltas: List<PurchaseStockDelta>,
    val updatedProducts: List<Product>,
    val upsertedBatches: List<ProductBatch>,
    val deletedBatchIds: List<String>,
    val deletedPurchaseItemIds: List<String>,
    val upsertedLedgerEntries: List<LedgerEntry>,
    val deletedLedgerEntries: List<LedgerEntry>,
    val updatedSuppliers: List<Supplier>,
    val cashLedgerEntries: List<com.example.data.model.CashLedgerEntry> = emptyList(),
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

interface PurchaseUpdateLocalStore : PurchaseSaveLocalStore {
    suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem>
    suspend fun deleteItemsForPurchase(purchaseId: String)
    suspend fun getBatchesByIdPrefix(prefix: String): List<ProductBatch>
    suspend fun deleteBatchesByIds(ids: List<String>)
    suspend fun getEntriesByReferenceId(referenceId: String): List<LedgerEntry>
    suspend fun getLedgerEntryById(entryId: String): LedgerEntry?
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
 * Performs all local Supplier Purchase Bill writes & edits in ONE atomic Room transaction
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
                        lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                            existingDismissed = currentProd.lowStockDismissed,
                            newStock = newStock,
                            threshold = currentProd.lowStockThreshold
                        ),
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

    /**
     * Atomically updates an existing Purchase bill in ONE Room transaction:
     * - Applies exact per-product stock delta (`newQty - oldQty`, clamped >= 0) and updates product cost/MRP/selling/expiry.
     * - Replaces PurchaseItems and deletes any removed items.
     * - Reconciles deterministic purchase batches (`batch_${purchaseId}_*`), preserving sold consumption when present.
     * - Updates/soft-deletes linked supplier ledger entries and recalculates balances for both old and new suppliers.
     */
    suspend fun updatePurchaseAtomically(
        local: PurchaseUpdateLocalStore,
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, ProductPriceUpdate> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        onReconcileCashLedgerInTx: (suspend (updatedPurchase: Purchase) -> List<com.example.data.model.CashLedgerEntry>)? = null
    ): PurchaseUpdateOutcome {
        val totalStartNs = System.nanoTime()
        val cleanPurchaseId = purchase.id.trim()
        require(cleanPurchaseId.isNotBlank()) { "Purchase bill ID must not be blank" }

        val localPurchase = purchase.copy(
            id = cleanPurchaseId,
            needsSync = true
        )

        val txStartNs = System.nanoTime()
        val txOutcome = local.runInTransaction {
            val existingPurchase = local.getPurchaseById(cleanPurchaseId)
            if (existingPurchase == null) {
                // Fall back to fresh save if missing locally
                val saveOut = savePurchaseAtomically(
                    local = local,
                    purchase = localPurchase,
                    items = items,
                    priceUpdates = priceUpdates,
                    nowMs = nowMs
                )
                val fallbackCashEntries = onReconcileCashLedgerInTx?.invoke(saveOut.purchase).orEmpty()
                return@runInTransaction PurchaseUpdateOutcome(
                    purchase = saveOut.purchase,
                    items = saveOut.items,
                    stockDeltas = saveOut.stockDeltas,
                    updatedProducts = saveOut.updatedProducts,
                    upsertedBatches = saveOut.createdBatches,
                    deletedBatchIds = emptyList(),
                    deletedPurchaseItemIds = emptyList(),
                    upsertedLedgerEntries = saveOut.ledgerEntries,
                    deletedLedgerEntries = emptyList(),
                    updatedSuppliers = listOfNotNull(saveOut.updatedSupplier),
                    cashLedgerEntries = fallbackCashEntries
                )
            }

            val oldItems = local.getItemsForPurchaseSync(cleanPurchaseId)
            val usedItemIds = mutableSetOf<String>()
            val normalizedItems = items.mapIndexed { idx, item ->
                val candidateId = item.id.trim()
                val resolvedId = if (candidateId.isNotBlank() && usedItemIds.add(candidateId)) {
                    candidateId
                } else {
                    var nextId = "${cleanPurchaseId}_item_${idx + 1}_${UUID.randomUUID().toString().take(4)}"
                    while (!usedItemIds.add(nextId)) {
                        nextId = "${cleanPurchaseId}_item_${UUID.randomUUID().toString().take(8)}"
                    }
                    nextId
                }
                item.copy(
                    id = resolvedId,
                    purchaseId = cleanPurchaseId
                )
            }

            val deletedPurchaseItemIds = oldItems
                .map { it.id }
                .filter { oldId -> normalizedItems.none { it.id == oldId } }

            // 1. Batch-load all referenced products (from both old and edited items)
            val allProductIds = (oldItems.map { it.productId.trim() } + normalizedItems.map { it.productId.trim() })
                .filter { it.isNotEmpty() }
                .distinct()
            val originalProductsById = if (allProductIds.isNotEmpty()) {
                local.getProductsByIds(allProductIds).associateBy { it.id }
            } else {
                emptyMap()
            }

            val oldQtyByProd = mutableMapOf<String, BigDecimal>()
            for (oldItem in oldItems) {
                val pid = oldItem.productId.trim()
                if (pid.isNotEmpty()) {
                    oldQtyByProd[pid] = (oldQtyByProd[pid] ?: BigDecimal.ZERO)
                        .add(BigDecimal.valueOf(oldItem.quantity.coerceAtLeast(0.0)))
                }
            }

            val newQtyByProd = mutableMapOf<String, BigDecimal>()
            val latestNewItemByProd = mutableMapOf<String, PurchaseItem>()
            for (newItem in normalizedItems) {
                val pid = newItem.productId.trim()
                if (pid.isNotEmpty()) {
                    newQtyByProd[pid] = (newQtyByProd[pid] ?: BigDecimal.ZERO)
                        .add(BigDecimal.valueOf(newItem.quantity.coerceAtLeast(0.0)))
                    latestNewItemByProd[pid] = newItem
                }
            }

            val workingProductsById = LinkedHashMap<String, Product>(originalProductsById)
            for (pid in allProductIds) {
                val currentProd = workingProductsById[pid] ?: continue
                val oldQty = oldQtyByProd[pid] ?: BigDecimal.ZERO
                val newQty = newQtyByProd[pid] ?: BigDecimal.ZERO
                val deltaQty = newQty.subtract(oldQty)
                val updatedStock = BigDecimal.valueOf(currentProd.currentStock)
                    .add(deltaQty)
                    .max(BigDecimal.ZERO)
                    .setScale(4, RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toDouble()

                val latestNewItem = latestNewItemByProd[pid]
                if (latestNewItem != null) {
                    val priceUpdate = priceUpdates[pid]
                    val resolvedExpiry = priceUpdate?.expiryDate?.trim()?.takeIf { it.isNotBlank() }
                        ?: latestNewItem.expiryDate.trim().takeIf { it.isNotBlank() }
                        ?: currentProd.expiryDate
                    val updatedCost = latestNewItem.unitCost.takeIf { it > 0.0 } ?: currentProd.costPrice
                    val updatedMrp = priceUpdate?.newMrp?.takeIf { it > 0.0 } ?: currentProd.mrp
                    val updatedSelling = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 } ?: currentProd.sellingPrice

                    workingProductsById[pid] = currentProd.copy(
                        currentStock = updatedStock,
                        costPrice = updatedCost,
                        mrp = updatedMrp,
                        sellingPrice = updatedSelling,
                        expiryDate = resolvedExpiry,
                        lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                            existingDismissed = currentProd.lowStockDismissed,
                            newStock = updatedStock,
                            threshold = currentProd.lowStockThreshold
                        ),
                        needsSync = true
                    )
                } else if (deltaQty.compareTo(BigDecimal.ZERO) != 0) {
                    // Product removed from bill -> only reverse its stock contribution
                    workingProductsById[pid] = currentProd.copy(
                        currentStock = updatedStock,
                        lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                            existingDismissed = currentProd.lowStockDismissed,
                            newStock = updatedStock,
                            threshold = currentProd.lowStockThreshold
                        ),
                        needsSync = true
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

            // 2. Reconcile deterministic ProductBatches created for this purchase
            val existingPurchaseBatches = local.getBatchesByIdPrefix("batch_${cleanPurchaseId}_")
            val oldBatchesById = existingPurchaseBatches.associateBy { it.id }
            val oldItemsById = oldItems.associateBy { it.id }
            val upsertedBatches = mutableListOf<ProductBatch>()

            for ((idx, item) in normalizedItems.withIndex()) {
                val pid = item.productId.trim()
                val priceUpdate = priceUpdates[pid]
                val resolvedExpiry = priceUpdate?.expiryDate?.trim()?.takeIf { it.isNotBlank() }
                    ?: item.expiryDate.trim().takeIf { it.isNotBlank() }
                    ?: ""
                val mfgDateClean = priceUpdate?.mfgDate?.trim().orEmpty()
                if (item.batchNumber.isNotBlank() || mfgDateClean.isNotBlank() || resolvedExpiry.isNotBlank()) {
                    val batchId = "batch_${cleanPurchaseId}_${item.id}"
                    val existingBatch = oldBatchesById[batchId]
                    val oldItem = oldItemsById[item.id]
                    val soldSoFar = if (existingBatch != null && oldItem != null) {
                        (oldItem.quantity - existingBatch.quantity).coerceAtLeast(0.0)
                    } else 0.0
                    val adjustedQty = (item.quantity - soldSoFar).coerceAtLeast(0.0)
                    val resolvedBatchNo = item.batchNumber.trim().ifBlank {
                        existingBatch?.batchNumber?.takeIf { it.isNotBlank() }
                            ?: "BATCH-${cleanPurchaseId.takeLast(6)}-${idx + 1}"
                    }
                    val finalSelling = priceUpdate?.newSellingPrice?.takeIf { it > 0.0 }
                        ?: workingProductsById[pid]?.sellingPrice
                        ?: existingBatch?.sellingPrice
                        ?: 0.0
                    upsertedBatches.add(
                        ProductBatch(
                            id = batchId,
                            productId = pid,
                            batchNumber = resolvedBatchNo,
                            expiryDate = resolvedExpiry,
                            costPrice = item.unitCost,
                            sellingPrice = finalSelling,
                            quantity = adjustedQty,
                            mfgDate = mfgDateClean,
                            needsSync = true
                        )
                    )
                }
            }

            val upsertedBatchIds = upsertedBatches.map { it.id }.toSet()
            val deletedBatchIds = existingPurchaseBatches
                .map { it.id }
                .filter { it !in upsertedBatchIds }

            // 3. Persist updated Purchase, replaced PurchaseItems, Products, and Batches
            local.insertPurchase(localPurchase)
            local.deleteItemsForPurchase(cleanPurchaseId)
            if (normalizedItems.isNotEmpty()) {
                local.insertPurchaseItems(normalizedItems)
            }
            if (updatedProducts.isNotEmpty()) {
                local.insertProducts(updatedProducts)
            }
            if (deletedBatchIds.isNotEmpty()) {
                local.deleteBatchesByIds(deletedBatchIds)
            }
            if (upsertedBatches.isNotEmpty()) {
                local.insertBatches(upsertedBatches)
            }

            // 4. Reconcile supplier ledger double-entry & supplier balance(s)
            val existingLinkedEntries = buildList {
                addAll(
                    local.getEntriesByReferenceId(cleanPurchaseId)
                        .filter { it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank() }
                )
                local.getLedgerEntryById(SupplierPurchaseLedgerRepairer.creditEntryIdForPurchase(cleanPurchaseId))
                    ?.let { add(it) }
                local.getLedgerEntryById(SupplierPurchaseLedgerRepairer.paymentEntryIdForPurchase(cleanPurchaseId))
                    ?.let { add(it) }
            }.distinctBy { it.id }

            val newSupplier = if (localPurchase.supplierId.isNotBlank()) {
                local.getSupplierById(localPurchase.supplierId)
            } else null

            val upsertedLedgerEntries = if (newSupplier != null) {
                SupplierPurchaseLedgerRepairer.buildPurchaseLedgerEntries(
                    purchase = localPurchase,
                    supplier = newSupplier
                )
            } else {
                emptyList()
            }
            val activeLedgerIds = upsertedLedgerEntries.map { it.id }.toSet()
            val deletedLedgerEntries = existingLinkedEntries
                .filter { it.id !in activeLedgerIds && !it.isDeleted }
                .map { it.copy(isDeleted = true, deletedAt = nowMs, needsSync = true) }

            if (upsertedLedgerEntries.isNotEmpty()) {
                local.insertLedgerEntries(upsertedLedgerEntries)
            }
            if (deletedLedgerEntries.isNotEmpty()) {
                local.insertLedgerEntries(deletedLedgerEntries)
            }

            val affectedSupplierIds = linkedSetOf<String>().apply {
                existingPurchase.supplierId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
                localPurchase.supplierId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
                existingLinkedEntries.forEach { entry ->
                    entry.partyId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }

            val updatedSuppliers = mutableListOf<Supplier>()
            for (supId in affectedSupplierIds) {
                val sup = local.getSupplierById(supId) ?: continue
                val allSupEntries = local.getLedgerEntriesForParty(sup.id)
                val newBal = LedgerCalculator.calculateSupplierBalance(sup.id, allSupEntries)
                val supWithBal = sup.copy(
                    balance = newBal,
                    needsSync = true
                )
                local.insertSupplier(supWithBal)
                updatedSuppliers.add(supWithBal)
            }

            val reconciledCashEntries = onReconcileCashLedgerInTx?.invoke(localPurchase).orEmpty()

            PurchaseUpdateOutcome(
                purchase = localPurchase,
                items = normalizedItems,
                stockDeltas = stockDeltas,
                updatedProducts = updatedProducts,
                upsertedBatches = upsertedBatches,
                deletedBatchIds = deletedBatchIds,
                deletedPurchaseItemIds = deletedPurchaseItemIds,
                upsertedLedgerEntries = upsertedLedgerEntries,
                deletedLedgerEntries = deletedLedgerEntries,
                updatedSuppliers = updatedSuppliers,
                cashLedgerEntries = reconciledCashEntries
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
