package com.example.util

import android.util.Log
import com.example.data.model.Product
import java.util.Locale

/**
 * Single shared margin & unit-normalization calculator used across:
 * - AI Business Advisor (Price Check cards, offline summary, Q&A)
 * - Quick Price Edit dialog
 * - Category & product analytics (P&L)
 * - Inventory screen (StockScreen & StockTabletDetailPane)
 */
object ProductMarginCalculator {

    private const val TAG = "AIAdvisor"

    private val PIECE_UNIT_SYNONYMS = setOf("piece", "pieces", "pc", "pcs", "unit", "units", "পিস", "টা", "টি")
    private val PACK_UNIT_SYNONYMS = setOf("packet", "packets", "pkt", "pkts", "pack", "packs", "strip", "strips", "প্যাকেট")
    private val BOX_UNIT_SYNONYMS = setOf("box", "boxes", "carton", "cartons", "বক্স")
    private val KG_UNIT_SYNONYMS = setOf("kg", "kgs", "kilogram", "kilograms", "কেজি")
    private val GRAM_UNIT_SYNONYMS = setOf("g", "gm", "gms", "gram", "grams", "গ্রাম")
    private val LITER_UNIT_SYNONYMS = setOf("l", "lt", "ltr", "ltrs", "liter", "liters", "litre", "litres", "লিটার")
    private val ML_UNIT_SYNONYMS = setOf("ml", "milliliter", "millilitre", "মিলি")

    data class ProductMarginResult(
        val normalizedCostPerBaseUnit: Double,
        val normalizedPricePerBaseUnit: Double,
        val profitPerBaseUnit: Double,
        val marginPercent: Double,
        val baseUnit: String,
        val packSize: Double
    )

    /**
     * Converts a quantity expressed in [rawUnit] into the product's base stock unit ([Product.unitType]).
     */
    fun unitToBaseMultiplier(product: Product, rawUnit: String?): Double {
        val unit = rawUnit?.trim().orEmpty()
        val primary = product.unitType.trim()
        if (unit.isEmpty() || unit.equals(primary, ignoreCase = true)) return 1.0

        val unitLower = unit.lowercase(Locale.ROOT)
        val primaryLower = primary.lowercase(Locale.ROOT)
        val secLower = product.secondaryUnitType.trim().lowercase(Locale.ROOT)

        if ((unitLower in PIECE_UNIT_SYNONYMS && primaryLower in PIECE_UNIT_SYNONYMS) ||
            (unitLower in PACK_UNIT_SYNONYMS && primaryLower in PACK_UNIT_SYNONYMS) ||
            (unitLower in BOX_UNIT_SYNONYMS && primaryLower in BOX_UNIT_SYNONYMS) ||
            (unitLower in KG_UNIT_SYNONYMS && primaryLower in KG_UNIT_SYNONYMS) ||
            (unitLower in GRAM_UNIT_SYNONYMS && primaryLower in GRAM_UNIT_SYNONYMS) ||
            (unitLower in LITER_UNIT_SYNONYMS && primaryLower in LITER_UNIT_SYNONYMS) ||
            (unitLower in ML_UNIT_SYNONYMS && primaryLower in ML_UNIT_SYNONYMS)
        ) {
            return 1.0
        }

        val packRatio: Double = when {
            product.secondaryUnitRatio > 1.0 -> product.secondaryUnitRatio
            product.piecesPerBox > 1 -> product.piecesPerBox.toDouble()
            product.bulkQuantity > 1.0 -> product.bulkQuantity
            else -> 0.0
        }

        // Product stocked in pieces, quantity in packet/box -> multiply by ratio
        if (primaryLower in PIECE_UNIT_SYNONYMS &&
            (unitLower in PACK_UNIT_SYNONYMS || unitLower in BOX_UNIT_SYNONYMS) &&
            packRatio > 1.0
        ) {
            return packRatio
        }

        // Product stocked in packets or boxes, quantity in pieces -> divide by ratio
        if ((primaryLower in PACK_UNIT_SYNONYMS || primaryLower in BOX_UNIT_SYNONYMS) &&
            unitLower in PIECE_UNIT_SYNONYMS &&
            packRatio > 1.0
        ) {
            return 1.0 / packRatio
        }

        // Synonym-matched secondary unit when secondaryUnitRatio > 1
        if (secLower.isNotEmpty() && product.secondaryUnitRatio > 1.0) {
            val secIsPack = secLower in PACK_UNIT_SYNONYMS || secLower in BOX_UNIT_SYNONYMS
            val unitIsPack = unitLower in PACK_UNIT_SYNONYMS || unitLower in BOX_UNIT_SYNONYMS
            if (secIsPack && unitIsPack) return product.secondaryUnitRatio
        }

        return PosCartLogic.toBaseMultiplier(product, unit)
    }

    fun resolvePackSize(product: Product): Double {
        return when {
            product.secondaryUnitRatio > 1.0 -> product.secondaryUnitRatio
            product.piecesPerBox > 1 -> product.piecesPerBox.toDouble()
            product.bulkQuantity > 1.0 -> product.bulkQuantity
            else -> 1.0
        }
    }

    /**
     * Core gross margin formula on already-normalized unit cost & unit selling price:
     * `(price - cost) / price * 100.0`.
     * Returns `null` when cost price or selling price is missing/non-positive.
     */
    fun calculateMarginPercent(cost: Double, price: Double): Double? {
        if (!cost.isFinite() || !price.isFinite() || cost <= 0.0 || price <= 0.0) {
            return null
        }
        return ((price - cost) / price) * 100.0
    }

    /**
     * Shared margin formula for aggregated period/category sales where [revenue] > 0.
     */
    fun calculateMarginFromTotals(revenue: Double, cost: Double): Double {
        if (!revenue.isFinite() || !cost.isFinite() || revenue <= 0.005) return 0.0
        return ((revenue - cost) / revenue) * 100.0
    }

    /**
     * Computes unit-normalized margin for a [Product] (with optional unit/pack overrides).
     * Logs `Log.d("AIAdvisor", ...)` whenever the computed margin is negative.
     * Returns `null` if cost price or selling price is missing (`<= 0.0`).
     */
    fun calculateProductMargin(
        product: Product,
        sellingPriceOverride: Double? = null,
        costPriceOverride: Double? = null,
        priceUnit: String = product.unitType,
        costUnit: String = product.unitType,
        pricePackSize: Double? = null,
        costPackSize: Double? = null,
        logNegative: Boolean = false
    ): ProductMarginResult? {
        val rawPrice = sellingPriceOverride ?: product.sellingPrice
        val rawCost = costPriceOverride ?: product.costPrice
        if (!rawPrice.isFinite() || !rawCost.isFinite() || rawPrice <= 0.0 || rawCost <= 0.0) {
            return null
        }

        val priceBaseFactor = if (pricePackSize != null && pricePackSize > 0.0) {
            pricePackSize
        } else {
            unitToBaseMultiplier(product, priceUnit).takeIf { it > 0.0 } ?: 1.0
        }
        val costBaseFactor = if (costPackSize != null && costPackSize > 0.0) {
            costPackSize
        } else {
            unitToBaseMultiplier(product, costUnit).takeIf { it > 0.0 } ?: 1.0
        }

        val normalizedPrice = rawPrice / priceBaseFactor
        val normalizedCost = rawCost / costBaseFactor
        val marginPct = calculateMarginPercent(cost = normalizedCost, price = normalizedPrice) ?: return null
        val profitPerBase = normalizedPrice - normalizedCost
        val effectivePackSize = costPackSize?.takeIf { it > 0.0 }
            ?: pricePackSize?.takeIf { it > 0.0 }
            ?: resolvePackSize(product)

        if (logNegative && marginPct < 0.0) {
            safeLogDebug(
                "Negative margin for '${product.nameEn.ifBlank { product.id }}': " +
                    "cost=$normalizedCost (raw=$rawCost, costUnit=${costUnit.ifBlank { product.unitType }}), " +
                    "price=$normalizedPrice (raw=$rawPrice, priceUnit=${priceUnit.ifBlank { product.unitType }}), " +
                    "unit=${product.unitType}, packSize=$effectivePackSize, " +
                    "margin=${String.format(Locale.US, "%.2f", marginPct)}%"
            )
        }

        return ProductMarginResult(
            normalizedCostPerBaseUnit = normalizedCost,
            normalizedPricePerBaseUnit = normalizedPrice,
            profitPerBaseUnit = profitPerBase,
            marginPercent = marginPct,
            baseUnit = product.unitType.ifBlank { "piece" },
            packSize = effectivePackSize
        )
    }

    private fun safeLogDebug(message: String) {
        try {
            Log.d(TAG, message)
        } catch (_: Throwable) {
            // Pure JVM unit tests do not mock android.util.Log
        }
    }
}
