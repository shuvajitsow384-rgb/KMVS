package com.example.util

import com.example.data.model.Product
import com.example.data.model.PurchaseItem
import java.util.Locale

data class ProductPriceUpdate(
    val newMrp: Double? = null,
    val newSellingPrice: Double? = null,
    val expiryDate: String = "",
    val mfgDate: String = ""
)

data class PurchaseBillLineDraft(
    val purchaseItem: PurchaseItem,
    val unitType: String,
    val newMrp: Double,
    val newSellingPrice: Double,
    val mfgDate: String = ""
)

enum class MarginHealth {
    NEUTRAL,
    HEALTHY,
    LOW,
    NEGATIVE,
    ABOVE_MRP
}

data class MarginPreview(
    val profitPerUnit: Double,
    val marginPercent: Double,
    val health: MarginHealth
)

object PurchaseBillHelper {

    fun sanitizeDecimalInput(raw: String, maxDecimals: Int = 2): String {
        val cleaned = raw.filter { it.isDigit() || it == '.' }
        val dotIdx = cleaned.indexOf('.')
        if (dotIdx < 0) return cleaned
        val integerPart = cleaned.substring(0, dotIdx)
        val fractionalPart = cleaned.substring(dotIdx + 1).replace(".", "").take(maxDecimals)
        return "$integerPart.$fractionalPart"
    }

    fun formatInputNumber(value: Double): String {
        return if (value <= 0.0) "" else ProductFormValidator.formatCleanNumber(value)
    }

    fun computeExpiryOffsetIso(months: Int): String {
        return ProductFormValidator.addMonthsIso(months)
    }

    fun computeMarginPreview(cost: Double, mrp: Double, sellingPrice: Double): MarginPreview {
        if (sellingPrice <= 0.0 && cost <= 0.0) {
            return MarginPreview(0.0, 0.0, MarginHealth.NEUTRAL)
        }
        if (sellingPrice <= 0.0) {
            return MarginPreview(0.0, 0.0, MarginHealth.NEUTRAL)
        }
        val profit = sellingPrice - cost
        val marginPct = if (sellingPrice > 0.0) (profit / sellingPrice) * 100.0 else 0.0
        val health = when {
            mrp > 0.0 && sellingPrice > mrp -> MarginHealth.ABOVE_MRP
            profit < 0.0 -> MarginHealth.NEGATIVE
            marginPct < 5.0 -> MarginHealth.LOW
            else -> MarginHealth.HEALTHY
        }
        return MarginPreview(
            profitPerUnit = profit,
            marginPercent = marginPct,
            health = health
        )
    }

    fun filterCatalogProducts(
        products: List<Product>,
        query: String,
        limit: Int = 40
    ): List<Product> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return products
                .sortedBy { it.nameEn.ifBlank { it.nameBn }.lowercase(Locale.ROOT) }
                .take(limit)
        }

        val lowerQuery = trimmed.lowercase(Locale.ROOT)
        val tokens = lowerQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

        val scored = products.mapNotNull { product ->
            val nameEn = product.nameEn.lowercase(Locale.ROOT)
            val nameBn = product.nameBn.lowercase(Locale.ROOT)
            val category = product.category.lowercase(Locale.ROOT)
            val primaryBarcode = product.barcode.lowercase(Locale.ROOT)
            val variantBarcodes = ProductFormValidator.extractVariantBarcodes(product.barcodeVariantsJson)
                .map { it.lowercase(Locale.ROOT) }

            val exactBarcode = primaryBarcode == lowerQuery || variantBarcodes.any { it == lowerQuery }
            if (exactBarcode) {
                return@mapNotNull product to 0
            }

            val allTokensMatch = tokens.all { token ->
                nameEn.contains(token) ||
                    nameBn.contains(token) ||
                    category.contains(token) ||
                    primaryBarcode.contains(token) ||
                    variantBarcodes.any { it.contains(token) }
            }
            if (!allTokensMatch) return@mapNotNull null

            val score = when {
                nameEn.startsWith(lowerQuery) || nameBn.startsWith(lowerQuery) -> 1
                primaryBarcode.startsWith(lowerQuery) || variantBarcodes.any { it.startsWith(lowerQuery) } -> 2
                nameEn.contains(lowerQuery) || nameBn.contains(lowerQuery) -> 3
                else -> 4
            }
            product to score
        }

        return scored
            .sortedWith(
                compareBy<Pair<Product, Int>> { it.second }
                    .thenBy { it.first.nameEn.ifBlank { it.first.nameBn }.lowercase(Locale.ROOT) }
            )
            .map { it.first }
            .take(limit)
    }
}
