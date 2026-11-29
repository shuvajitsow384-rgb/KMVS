package com.example.ui.model

import com.example.data.model.Product

data class CartItem(
    val id: String,
    val product: Product,
    val unitType: String,
    val quantity: Double,
    val unitPrice: Double,
    val costPrice: Double,
    val mrp: Double = 0.0,
    val variantBarcode: String = "",
    val isWholesaleApplied: Boolean = false,
    val isBoxApplied: Boolean = false,
    val isBulkApplied: Boolean = false,
    /**
     * When an item is added via "Buy by Amount (₹)", stores the exact entered rupee amount
     * (e.g. 100.00) while [quantity] holds `exactSubtotal / unitPrice`, so the line total stays
     * exact with no ₹0.01 rounding drift.
     */
    val exactSubtotal: Double? = null
) {
    val subtotal: Double
        get() = exactSubtotal ?: (quantity * unitPrice)

    val totalCost: Double
        get() = quantity * costPrice
}
