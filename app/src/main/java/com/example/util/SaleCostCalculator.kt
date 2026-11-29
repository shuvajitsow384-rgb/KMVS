package com.example.util

import com.example.data.model.Product
import com.example.data.model.SaleItem
import org.json.JSONArray
import kotlin.math.abs

object SaleCostCalculator {

    private val KG_UNITS = setOf("kg", "kilogram", "kilograms")
    private val GRAM_UNITS = setOf("g", "gm", "gms", "gram", "grams")
    private val LITER_UNITS = setOf("ltr", "liter", "liters", "litre", "litres", "l")
    private val ML_UNITS = setOf("ml", "milliliter", "milliliters", "millilitre", "millilitres")

    fun resolveUnitConversionFactor(product: Product, soldUnitType: String): Double {
        val unit = soldUnitType.trim()
        val primary = product.unitType.trim()
        if (unit.isEmpty() || unit.equals(primary, ignoreCase = true)) {
            return 1.0
        }

        val primaryLower = primary.lowercase()
        val unitLower = unit.lowercase()
        if (primaryLower in KG_UNITS && unitLower in GRAM_UNITS) {
            val ratio = if (product.secondaryUnitType.trim().lowercase() in GRAM_UNITS && product.secondaryUnitRatio > 1.0) {
                product.secondaryUnitRatio
            } else 1000.0
            return 1.0 / ratio
        }
        if (primaryLower in GRAM_UNITS && unitLower in KG_UNITS) return 1000.0
        if (primaryLower in LITER_UNITS && unitLower in ML_UNITS) {
            val ratio = if (product.secondaryUnitType.trim().lowercase() in ML_UNITS && product.secondaryUnitRatio > 1.0) {
                product.secondaryUnitRatio
            } else 1000.0
            return 1.0 / ratio
        }
        if (primaryLower in ML_UNITS && unitLower in LITER_UNITS) return 1000.0

        if (product.bulkUnitType.isNotBlank() &&
            unit.equals(product.bulkUnitType.trim(), ignoreCase = true) &&
            product.bulkQuantity > 0.0
        ) {
            return product.bulkQuantity
        }

        if (unit.equals("box", ignoreCase = true)) {
            if (product.secondaryUnitType.trim().equals("box", ignoreCase = true) && product.secondaryUnitRatio > 0.0) {
                return product.secondaryUnitRatio
            }
            if (product.piecesPerBox > 0) {
                return product.piecesPerBox.toDouble()
            }
        }

        if (product.secondaryUnitType.isNotBlank() &&
            unit.equals(product.secondaryUnitType.trim(), ignoreCase = true)
        ) {
            if (product.secondaryUnitRatio > 0.0) return product.secondaryUnitRatio
            return 1.0
        }

        if (primaryLower == "box" && unitLower == "piece" && product.piecesPerBox > 0) {
            return 1.0 / product.piecesPerBox.toDouble()
        }

        return 1.0
    }

    fun resolveVariantCostPrice(product: Product, variantBarcode: String): Double? {
        val target = variantBarcode.trim()
        val jsonStr = product.barcodeVariantsJson
        if (target.isEmpty() || jsonStr.isBlank() || jsonStr == "[]") return null

        return try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val vBarcode = obj.optString("barcode", "").trim()
                if (vBarcode.equals(target, ignoreCase = true)) {
                    val vCost = obj.optDouble("costPrice", 0.0)
                    if (!vCost.isNaN() && vCost > 0.0) {
                        return vCost
                    }
                    val vName = obj.optString("name", "").trim()
                    if (vName.isNotBlank()) {
                        return product.costPrice * resolveUnitConversionFactor(product, vName)
                    }
                    return product.costPrice
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun resolveUnitCost(
        product: Product,
        soldUnitType: String,
        variantBarcode: String = ""
    ): Double {
        if (variantBarcode.isNotBlank()) {
            resolveVariantCostPrice(product, variantBarcode)?.let { return it }
        }
        return product.costPrice * resolveUnitConversionFactor(product, soldUnitType)
    }

    fun normalizeSaleItem(item: SaleItem, product: Product?): SaleItem {
        val resolvedUnitCost = if (product != null) {
            val expectedUnitCost = resolveUnitCost(product, item.unitType, item.variantBarcode)
            val factor = resolveUnitConversionFactor(product, item.unitType)
            when {
                item.costPrice <= 0.0 -> expectedUnitCost
                item.variantBarcode.isBlank() &&
                    factor > 1.0 &&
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
