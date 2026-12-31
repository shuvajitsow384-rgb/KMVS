package com.example.util

import com.example.data.model.Product
import com.example.data.model.SaleItem
import kotlin.math.abs

object SaleCostCalculator {

    fun resolveUnitConversionFactor(
        product: Product,
        soldUnitType: String,
        variantBarcode: String = ""
    ): Double {
        return PosCartLogic.toBaseMultiplier(product, soldUnitType, variantBarcode)
    }

    fun resolveVariantCostPrice(product: Product, variantBarcode: String): Double? {
        val target = variantBarcode.trim()
        if (target.isEmpty()) return null
        val rec = ProductVariantParser.findMatchingRecord(product, variantBarcode = target) ?: return null
        val qty = ProductVariantParser.resolveEffectivePackQty(product, rec)
        val unscaledCost = VariantPackSizeHelper.isLikelyUnscaledCost(
            enteredCost = rec.costPrice,
            enteredSell = rec.unitPrice,
            basePackQty = qty,
            baseCostPrice = product.costPrice,
            baseSellingPrice = product.sellingPrice
        )
        if (!unscaledCost && rec.costPrice > 0.0 && rec.costPrice.isFinite()) {
            return rec.costPrice
        }
        return if (product.costPrice > 0.0) PosCartLogic.roundClean(product.costPrice * qty, 4) else rec.costPrice
    }

    fun resolveUnitCost(
        product: Product,
        soldUnitType: String,
        variantBarcode: String = ""
    ): Double {
        if (variantBarcode.isNotBlank()) {
            resolveVariantCostPrice(product, variantBarcode)?.let { return it }
        }
        PosCartLogic.resolveBulkTier(product, unitType = soldUnitType)?.let { tier ->
            if (tier.costPrice > 0.0 && tier.costPrice.isFinite()) {
                return tier.costPrice
            }
        }
        return product.costPrice * resolveUnitConversionFactor(product, soldUnitType, variantBarcode)
    }

    fun normalizeSaleItem(item: SaleItem, product: Product?): SaleItem {
        val resolvedUnitCost = if (product != null) {
            val expectedUnitCost = resolveUnitCost(product, item.unitType, item.variantBarcode)
            val factor = resolveUnitConversionFactor(product, item.unitType, item.variantBarcode)
            when {
                item.costPrice <= 0.0 -> expectedUnitCost
                item.variantBarcode.isBlank() &&
                    abs(factor - 1.0) > 1e-4 &&
                    product.costPrice > 0.0 &&
                    abs(item.costPrice - product.costPrice) < 1e-6 -> expectedUnitCost
                else -> item.costPrice
            }
        } else {
            item.costPrice.coerceAtLeast(0.0)
        }

        val cleanSubtotal = if (item.subtotal > 0.0) {
            BillDiscountCalculator.round2(item.subtotal)
        } else {
            BillDiscountCalculator.round2(item.unitPrice * item.quantity)
        }
        val cleanTotalCost = resolvedUnitCost * item.quantity
        return item.copy(
            costPrice = resolvedUnitCost,
            subtotal = cleanSubtotal,
            totalCost = cleanTotalCost
        )
    }
}
