package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import kotlin.math.round

data class FefoDeductionResult(
    val updatedBatches: List<ProductBatch>,
    val nextActiveExpiryDate: String?,
    val remainingUndeductedQty: Double
)

data class BatchDriftItem(
    val product: Product,
    val batchTotalQty: Double,
    val actualProductStock: Double,
    val excessBatchQty: Double
)

data class BatchReconcilePlan(
    val driftedProducts: List<BatchDriftItem>,
    val batchesToUpdate: List<ProductBatch>,
    val productsToUpdate: List<Product>
) {
    val hasDrift: Boolean get() = driftedProducts.isNotEmpty()
    val driftedBatchCount: Int get() = batchesToUpdate.size
}

/**
 * Pure FEFO (First Expired, First Out) batch deduction and stock reconciliation engine.
 * Keeps ProductBatch quantities and Product.expiryDate aligned across POS sales,
 * online orders, Stock-OUT write-offs, and legacy stuck-batch repair.
 */
object ExpiryBatchFefoEngine {

    private const val EPSILON = 0.0005

    private fun roundQty(value: Double): Double {
        val rounded = round(value.coerceAtLeast(0.0) * 1000.0) / 1000.0
        return if (rounded < EPSILON) 0.0 else rounded
    }

    /**
     * Sorts batches in strict FEFO order:
     * 1. Earliest parsed expiry timestamp first (already expired -> expiring soon -> safe)
     * 2. Undated or unparseable batches last
     * 3. Deterministic tie-breaker by batch id
     */
    fun sortBatchesFefo(
        batches: List<ProductBatch>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ProductBatch> {
        return batches.sortedWith(
            compareBy<ProductBatch> { batch ->
                val parsed = ExpiryUtils.parseExpiry(batch.expiryDate, nowMillis = nowMillis)
                parsed?.timestampMillis ?: Long.MAX_VALUE
            }.thenBy { it.expiryDate.isBlank() }
                .thenBy { it.id }
        )
    }

    /**
     * Returns the earliest expiryDate among active (quantity > 0) dated batches,
     * or null if no active dated batch remains.
     */
    fun findNextActiveBatchExpiry(
        batches: List<ProductBatch>,
        nowMillis: Long = System.currentTimeMillis()
    ): String? {
        val activeDated = batches.filter { it.quantity > EPSILON && it.expiryDate.isNotBlank() }
        if (activeDated.isEmpty()) return null
        return sortBatchesFefo(activeDated, nowMillis = nowMillis)
            .firstOrNull()
            ?.expiryDate
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * Deducts [deductQty] from [batches] in FEFO order.
     * If [targetBatchId] is specified (for example, writing off a specific expired batch),
     * that batch is deducted first before overflowing to remaining active batches in FEFO order.
     *
     * Returns only the batches whose quantities actually changed (marked needsSync = true),
     * along with the next earliest active batch expiry date.
     */
    fun deductFromBatches(
        batches: List<ProductBatch>,
        deductQty: Double,
        targetBatchId: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): FefoDeductionResult {
        val cleanDeduct = roundQty(deductQty)
        if (cleanDeduct <= EPSILON || batches.isEmpty()) {
            return FefoDeductionResult(
                updatedBatches = emptyList(),
                nextActiveExpiryDate = findNextActiveBatchExpiry(batches, nowMillis),
                remainingUndeductedQty = cleanDeduct
            )
        }

        val activeBatches = batches.filter { it.quantity > EPSILON }
        if (activeBatches.isEmpty()) {
            return FefoDeductionResult(
                updatedBatches = emptyList(),
                nextActiveExpiryDate = null,
                remainingUndeductedQty = cleanDeduct
            )
        }

        val fefoOrdered = sortBatchesFefo(activeBatches, nowMillis = nowMillis)
        val deductionOrder = if (!targetBatchId.isNullOrBlank()) {
            val target = fefoOrdered.firstOrNull { it.id == targetBatchId }
            if (target != null) {
                listOf(target) + fefoOrdered.filterNot { it.id == targetBatchId }
            } else {
                fefoOrdered
            }
        } else {
            fefoOrdered
        }

        var remaining = cleanDeduct
        val updatedById = linkedMapOf<String, ProductBatch>()

        for (batch in deductionOrder) {
            if (remaining <= EPSILON) break
            val available = roundQty(batch.quantity)
            if (available <= EPSILON) continue
            val take = minOf(available, remaining)
            val newQty = roundQty(available - take)
            remaining = roundQty(remaining - take)
            if (kotlin.math.abs(newQty - batch.quantity) > EPSILON / 2.0) {
                updatedById[batch.id] = batch.copy(
                    quantity = newQty,
                    needsSync = true
                )
            }
        }

        val finalState = batches.map { updatedById[it.id] ?: it }
        val nextExpiry = findNextActiveBatchExpiry(finalState, nowMillis = nowMillis)

        return FefoDeductionResult(
            updatedBatches = updatedById.values.toList(),
            nextActiveExpiryDate = nextExpiry,
            remainingUndeductedQty = remaining
        )
    }

    /**
     * Synchronizes a product's top-level [Product.expiryDate] after batch edits or deductions.
     * - If active dated batches remain, adopts the soonest expiring active batch date.
     * - Otherwise preserves [product.expiryDate] so sold-out items remain visible in the
     *   Sold-Out cleanup tab until cleared or restocked.
     */
    fun resolveSyncedProductExpiryDate(
        product: Product,
        productBatches: List<ProductBatch>,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val nextBatchExpiry = findNextActiveBatchExpiry(productBatches, nowMillis = nowMillis)
        return nextBatchExpiry ?: product.expiryDate
    }

    /**
     * Scans all products and batches to detect legacy/stuck batches whose combined active quantity
     * exceeds [Product.currentStock] (for example, when past POS sales deducted product stock
     * without deducting batches). Builds a 1-tap FEFO reconciliation plan that trims the oldest
     * batches first until each product's batches align with [Product.currentStock].
     */
    fun buildStuckBatchReconcilePlan(
        products: List<Product>,
        allBatches: List<ProductBatch>,
        nowMillis: Long = System.currentTimeMillis()
    ): BatchReconcilePlan {
        val batchesByProduct = allBatches.groupBy { it.productId }
        val driftedProducts = mutableListOf<BatchDriftItem>()
        val batchesToUpdate = mutableListOf<ProductBatch>()
        val productsToUpdate = mutableListOf<Product>()

        for (product in products) {
            val productBatches = batchesByProduct[product.id].orEmpty()
            val activeBatches = productBatches.filter { it.quantity > EPSILON }
            if (activeBatches.isEmpty()) continue

            val batchTotal = roundQty(activeBatches.sumOf { it.quantity })
            val actualStock = roundQty(product.currentStock.coerceAtLeast(0.0))
            val excess = roundQty(batchTotal - actualStock)

            if (excess > 0.001) {
                driftedProducts.add(
                    BatchDriftItem(
                        product = product,
                        batchTotalQty = batchTotal,
                        actualProductStock = actualStock,
                        excessBatchQty = excess
                    )
                )

                val deduction = deductFromBatches(
                    batches = productBatches,
                    deductQty = excess,
                    nowMillis = nowMillis
                )
                batchesToUpdate.addAll(deduction.updatedBatches)

                val syncedExpiry = deduction.nextActiveExpiryDate
                if (!syncedExpiry.isNullOrBlank() && syncedExpiry != product.expiryDate.trim()) {
                    productsToUpdate.add(
                        product.copy(
                            expiryDate = syncedExpiry,
                            needsSync = true
                        )
                    )
                }
            }
        }

        return BatchReconcilePlan(
            driftedProducts = driftedProducts,
            batchesToUpdate = batchesToUpdate,
            productsToUpdate = productsToUpdate
        )
    }
}
