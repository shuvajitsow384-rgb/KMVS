package com.example.util

import com.example.data.model.Product
import kotlin.math.round

data class ReorderHubBuckets(
    val activeAll: List<Product>,
    val activeOutOfStock: List<Product>,
    val activeLowStock: List<Product>,
    val dismissed: List<Product>
)

/**
 * Single source of truth for low-stock alert visibility, Reorder Hub bucketing,
 * PO cost calculations, and automatic dismiss clearing upon restock.
 *
 * Notice that `lowStockDismissed` suppresses warning/reorder alerts only — it never
 * alters actual stock quantities, prices, or POS sellability.
 */
object LowStockAlertPolicy {

    fun isLowStockOrOut(product: Product): Boolean {
        if (product.isDeleted) return false
        return product.currentStock <= product.lowStockThreshold
    }

    fun isActiveLowStockAlert(product: Product): Boolean {
        if (product.isDeleted || product.lowStockDismissed) return false
        return product.currentStock <= product.lowStockThreshold
    }

    fun isDismissedLowStockAlert(product: Product): Boolean {
        if (product.isDeleted || !product.lowStockDismissed) return false
        return product.currentStock <= product.lowStockThreshold
    }

    fun isActiveOutOfStockAlert(product: Product): Boolean {
        return isActiveLowStockAlert(product) && product.currentStock <= 0.0
    }

    fun isActiveLowStockOnlyAlert(product: Product): Boolean {
        return isActiveLowStockAlert(product) && product.currentStock > 0.0
    }

    /**
     * Automatically clears `lowStockDismissed` when a restock (or threshold adjustment)
     * brings [newStock] strictly above [threshold] so the item will alert again next time
     * stock runs low. Keeps the existing flag untouched while stock remains <= threshold.
     */
    fun resolveDismissedAfterStockOrThreshold(
        existingDismissed: Boolean,
        newStock: Double,
        threshold: Double
    ): Boolean {
        if (!existingDismissed) return false
        return newStock <= threshold
    }

    fun partitionForReorderHub(products: List<Product>): ReorderHubBuckets {
        val activeAll = mutableListOf<Product>()
        val activeOut = mutableListOf<Product>()
        val activeLow = mutableListOf<Product>()
        val dismissed = mutableListOf<Product>()

        for (product in products) {
            if (!isLowStockOrOut(product)) continue
            if (product.lowStockDismissed) {
                dismissed.add(product)
            } else {
                activeAll.add(product)
                if (product.currentStock <= 0.0) {
                    activeOut.add(product)
                } else {
                    activeLow.add(product)
                }
            }
        }
        return ReorderHubBuckets(
            activeAll = activeAll,
            activeOutOfStock = activeOut,
            activeLowStock = activeLow,
            dismissed = dismissed
        )
    }

    fun computeSuggestedOrderQty(product: Product): Double {
        val suggested = ((product.lowStockThreshold * 2.0) - product.currentStock).coerceAtLeast(1.0)
        return round(suggested * 10.0) / 10.0
    }

    fun resolvePoTargetProducts(
        activeProducts: List<Product>,
        selectedIds: Collection<String>
    ): List<Product> {
        val nonDismissed = activeProducts.filter { isActiveLowStockAlert(it) }
        val selectedSet = selectedIds.toSet()
        val chosen = nonDismissed.filter { it.id in selectedSet }
        return if (chosen.isNotEmpty()) chosen else nonDismissed
    }

    fun computeEstimatedOrderCost(
        products: List<Product>,
        orderQuantities: Map<String, Double>
    ): Double {
        return products
            .asSequence()
            .filter { isActiveLowStockAlert(it) }
            .sumOf { p ->
                val qty = (orderQuantities[p.id] ?: computeSuggestedOrderQty(p)).coerceAtLeast(0.0)
                qty * p.costPrice.coerceAtLeast(0.0)
            }
    }
}
