package com.example.util

import com.example.data.model.Product
import java.util.Locale
import kotlin.math.abs

/**
 * Contextual one-tap pack size preset for Barcode Variants or Bulk / Pack Tiers.
 */
data class PackSizePreset(
    val label: String,
    val unitLabel: String,
    val displayQty: Double,
    val basePackQty: Double,
    val suggestedName: String
)

/**
 * Summary of an idempotent historical variant-cost repair pass.
 */
data class VariantCostRepairReport(
    val repairedProducts: List<Product> = emptyList(),
    val repairedVariantCount: Int = 0
) {
    val hasChanges: Boolean get() = repairedProducts.isNotEmpty()
}

/**
 * Pure-Kotlin calculation engine for Barcode Variants & Pack Sizes:
 *  - Bidirectional sub-unit conversion (`ml` <-> `liter`, `gm` <-> `kg`)
 *  - Contextual one-tap pack size presets for liquid, weight, and count items
 *  - Proportional Sell / Cost / MRP scaling with manual-override detection
 *  - Unambiguous pack vs. base-unit label formatting
 *  - Safe, idempotent auto-repair for existing variants whose saved cost was left unscaled
 */
object VariantPackSizeHelper {

    private enum class UnitFamily {
        LIQUID_BASE,
        LIQUID_SUB,
        WEIGHT_BASE,
        WEIGHT_SUB,
        COUNT_BASE,
        OTHER
    }

    private fun classifyUnit(unit: String): UnitFamily {
        return when (unit.trim().lowercase(Locale.ROOT)) {
            "liter", "litre", "liters", "litres", "l", "ltr", "ltrs" -> UnitFamily.LIQUID_BASE
            "ml", "milliliter", "millilitre", "milliliters", "millilitres" -> UnitFamily.LIQUID_SUB
            "kg", "kgs", "kilogram", "kilograms", "kilo" -> UnitFamily.WEIGHT_BASE
            "gm", "gms", "g", "gram", "grams" -> UnitFamily.WEIGHT_SUB
            "piece", "pieces", "pc", "pcs", "unit", "units", "no", "nos" -> UnitFamily.COUNT_BASE
            else -> UnitFamily.OTHER
        }
    }

    /**
     * Returns the multiplier converting 1 unit of [inputUnit] into [baseUnit].
     * Examples:
     *  - `conversionFactorToBase("ml", "liter") == 0.001` (500 ml = 0.5 liter)
     *  - `conversionFactorToBase("gm", "kg") == 0.001` (250 gm = 0.25 kg)
     *  - `conversionFactorToBase("liter", "ml") == 1000.0` (1 liter = 1000 ml)
     *  - `conversionFactorToBase("bottle", "liter") == 1.0` (input is already in baseUnit)
     */
    fun conversionFactorToBase(inputUnit: String, baseUnit: String): Double {
        val inputFamily = classifyUnit(inputUnit)
        val baseFamily = classifyUnit(baseUnit)
        return when {
            baseFamily == UnitFamily.LIQUID_BASE && inputFamily == UnitFamily.LIQUID_SUB -> 0.001
            baseFamily == UnitFamily.LIQUID_SUB && inputFamily == UnitFamily.LIQUID_BASE -> 1000.0
            baseFamily == UnitFamily.WEIGHT_BASE && inputFamily == UnitFamily.WEIGHT_SUB -> 0.001
            baseFamily == UnitFamily.WEIGHT_SUB && inputFamily == UnitFamily.WEIGHT_BASE -> 1000.0
            else -> 1.0
        }
    }

    /**
     * True when [inputUnit] automatically converts to/from [baseUnit] (e.g. `ml` <-> `liter`, `gm` <-> `kg`).
     */
    fun isSubUnitConverted(inputUnit: String, baseUnit: String): Boolean {
        return abs(conversionFactorToBase(inputUnit, baseUnit) - 1.0) > 1e-6
    }

    /**
     * Converts a user-entered quantity in [inputUnit] into canonical base-unit stock deduction quantity.
     */
    fun displayQtyToBasePackQty(displayQty: Double, inputUnit: String, baseUnit: String): Double {
        if (!displayQty.isFinite() || displayQty <= 0.0) return 0.0
        val factor = conversionFactorToBase(inputUnit, baseUnit)
        return PosCartLogic.roundClean(displayQty * factor, 6)
    }

    /**
     * Converts a canonical base-unit stock deduction quantity into the user-facing input quantity
     * for [inputUnit] (e.g. `0.5` liter -> `500` when `inputUnit = "ml"`).
     */
    fun basePackQtyToDisplayQty(basePackQty: Double, inputUnit: String, baseUnit: String): Double {
        if (!basePackQty.isFinite() || basePackQty <= 0.0) return 0.0
        val factor = conversionFactorToBase(inputUnit, baseUnit)
        return PosCartLogic.roundClean(basePackQty / factor, 6)
    }

    /**
     * Formats the editable quantity text shown in the Pack Qty field for a given [basePackQty] and [inputUnit].
     */
    fun formatDisplayQtyForUnit(basePackQty: Double, inputUnit: String, baseUnit: String): String {
        val displayQty = basePackQtyToDisplayQty(basePackQty, inputUnit, baseUnit)
        return if (displayQty > 0.0) ProductFormValidator.formatCleanNumber(displayQty) else ""
    }

    /**
     * Returns contextual one-tap presets for Barcode Variants based on the product's [baseUnit].
     */
    fun variantPresetsForBaseUnit(baseUnit: String): List<PackSizePreset> {
        return when (classifyUnit(baseUnit)) {
            UnitFamily.LIQUID_BASE -> listOf(
                PackSizePreset("100 ml", "ml", 100.0, 0.1, "100 ml"),
                PackSizePreset("250 ml", "ml", 250.0, 0.25, "250 ml"),
                PackSizePreset("500 ml", "ml", 500.0, 0.5, "500 ml"),
                PackSizePreset("1 L", "liter", 1.0, 1.0, "1 Liter"),
                PackSizePreset("2 L", "liter", 2.0, 2.0, "2 Liter"),
                PackSizePreset("5 L", "liter", 5.0, 5.0, "5 Liter")
            )
            UnitFamily.LIQUID_SUB -> listOf(
                PackSizePreset("100 ml", "ml", 100.0, 100.0, "100 ml"),
                PackSizePreset("250 ml", "ml", 250.0, 250.0, "250 ml"),
                PackSizePreset("500 ml", "ml", 500.0, 500.0, "500 ml"),
                PackSizePreset("1 L", "liter", 1.0, 1000.0, "1 Liter"),
                PackSizePreset("2 L", "liter", 2.0, 2000.0, "2 Liter")
            )
            UnitFamily.WEIGHT_BASE -> listOf(
                PackSizePreset("100 gm", "gm", 100.0, 0.1, "100 gm"),
                PackSizePreset("250 gm", "gm", 250.0, 0.25, "250 gm"),
                PackSizePreset("500 gm", "gm", 500.0, 0.5, "500 gm"),
                PackSizePreset("1 kg", "kg", 1.0, 1.0, "1 kg"),
                PackSizePreset("2 kg", "kg", 2.0, 2.0, "2 kg"),
                PackSizePreset("5 kg", "kg", 5.0, 5.0, "5 kg")
            )
            UnitFamily.WEIGHT_SUB -> listOf(
                PackSizePreset("100 gm", "gm", 100.0, 100.0, "100 gm"),
                PackSizePreset("250 gm", "gm", 250.0, 250.0, "250 gm"),
                PackSizePreset("500 gm", "gm", 500.0, 500.0, "500 gm"),
                PackSizePreset("1 kg", "kg", 1.0, 1000.0, "1 kg"),
                PackSizePreset("2 kg", "kg", 2.0, 2000.0, "2 kg")
            )
            UnitFamily.COUNT_BASE -> listOf(
                PackSizePreset("2 pcs", "packet", 2.0, 2.0, "2 Pack"),
                PackSizePreset("5 pcs", "packet", 5.0, 5.0, "5 Pack"),
                PackSizePreset("6 pcs", "pack", 6.0, 6.0, "6 Pack"),
                PackSizePreset("12 pcs", "dozen", 12.0, 12.0, "12 Pack"),
                PackSizePreset("24 pcs", "box", 24.0, 24.0, "24 Box")
            )
            UnitFamily.OTHER -> listOf(
                PackSizePreset("0.5x", "pack", 0.5, 0.5, "Half Pack"),
                PackSizePreset("1x", baseUnit.trim().ifBlank { "pack" }, 1.0, 1.0, "1 Pack"),
                PackSizePreset("2x", "pack", 2.0, 2.0, "2 Pack"),
                PackSizePreset("6x", "pack", 6.0, 6.0, "6 Pack"),
                PackSizePreset("12x", "box", 12.0, 12.0, "12 Box")
            )
        }
    }

    /**
     * Returns contextual one-tap presets for Bulk / Pack Tiers.
     * Always uses container/pack unit names distinct from [baseUnit] so primary bulk validation stays valid.
     */
    fun bulkPresetsForBaseUnit(baseUnit: String): List<PackSizePreset> {
        val cleanBase = baseUnit.trim().lowercase(Locale.ROOT)
        fun distinctUnit(preferred: String, fallback: String): String {
            return if (preferred.equals(cleanBase, ignoreCase = true)) fallback else preferred
        }
        return when (classifyUnit(baseUnit)) {
            UnitFamily.LIQUID_BASE -> listOf(
                PackSizePreset("250 ml", distinctUnit("pouch", "pack"), 0.25, 0.25, "250 ml"),
                PackSizePreset("500 ml", distinctUnit("bottle", "pack"), 0.5, 0.5, "500 ml"),
                PackSizePreset("2 L", distinctUnit("bottle", "pack"), 2.0, 2.0, "2 Liter"),
                PackSizePreset("5 L", distinctUnit("jar", "can"), 5.0, 5.0, "5 Liter"),
                PackSizePreset("15 L", distinctUnit("tin", "carton"), 15.0, 15.0, "15 Liter")
            )
            UnitFamily.WEIGHT_BASE -> listOf(
                PackSizePreset("250 gm", distinctUnit("pouch", "pack"), 0.25, 0.25, "250 gm"),
                PackSizePreset("500 gm", distinctUnit("packet", "pack"), 0.5, 0.5, "500 gm"),
                PackSizePreset("5 kg", distinctUnit("bag", "pack"), 5.0, 5.0, "5 kg"),
                PackSizePreset("10 kg", distinctUnit("bag", "sack"), 10.0, 10.0, "10 kg"),
                PackSizePreset("25 kg", distinctUnit("sack", "bag"), 25.0, 25.0, "25 kg")
            )
            UnitFamily.LIQUID_SUB -> listOf(
                PackSizePreset("250 ml", distinctUnit("pouch", "pack"), 250.0, 250.0, "250 ml"),
                PackSizePreset("500 ml", distinctUnit("bottle", "pack"), 500.0, 500.0, "500 ml"),
                PackSizePreset("1 L", distinctUnit("bottle", "jar"), 1000.0, 1000.0, "1 Liter")
            )
            UnitFamily.WEIGHT_SUB -> listOf(
                PackSizePreset("250 gm", distinctUnit("pouch", "pack"), 250.0, 250.0, "250 gm"),
                PackSizePreset("500 gm", distinctUnit("packet", "pack"), 500.0, 500.0, "500 gm"),
                PackSizePreset("1 kg", distinctUnit("bag", "packet"), 1000.0, 1000.0, "1 kg")
            )
            else -> listOf(
                PackSizePreset("6 pcs", distinctUnit("pack", "bundle"), 6.0, 6.0, "6 Pack"),
                PackSizePreset("12 pcs", distinctUnit("dozen", "pack"), 12.0, 12.0, "12 Pack"),
                PackSizePreset("24 pcs", distinctUnit("box", "carton"), 24.0, 24.0, "24 Box"),
                PackSizePreset("50 pcs", distinctUnit("carton", "bundle"), 50.0, 50.0, "50 Carton")
            )
        }
    }

    /**
     * Checks whether [currentName] is blank or matches one of the preset suggested names so tapping
     * another preset smoothly updates the name without overwriting a custom user-typed variant name.
     */
    fun isPresetDerivedName(currentName: String, baseUnit: String): Boolean {
        val trimmed = currentName.trim()
        if (trimmed.isEmpty()) return true
        val presets = variantPresetsForBaseUnit(baseUnit)
        return presets.any {
            it.suggestedName.equals(trimmed, ignoreCase = true) ||
                it.label.equals(trimmed, ignoreCase = true)
        }
    }

    /**
     * Proportionally scales a per-base-unit price (selling, cost, or MRP) by [basePackQty].
     */
    fun scalePriceForPack(basePrice: Double, basePackQty: Double): Double {
        if (!basePrice.isFinite() || !basePackQty.isFinite() || basePrice <= 0.0 || basePackQty <= 0.0) {
            return 0.0
        }
        return PosCartLogic.roundClean(basePrice * basePackQty, 2)
    }

    /**
     * Formats a proportionally scaled price for text fields, or empty string when basePrice <= 0.
     */
    fun formatScaledPrice(basePrice: Double, basePackQty: Double): String {
        val scaled = scalePriceForPack(basePrice, basePackQty)
        return if (scaled > 0.0) ProductFormValidator.formatCleanNumber(scaled) else ""
    }

    /**
     * True when [value] matches the proportional scaled price for [basePrice] * [basePackQty]
     * within standard rounding tolerance (₹0.02).
     */
    fun matchesScaledPrice(value: Double, basePrice: Double, basePackQty: Double): Boolean {
        if (basePrice <= 0.0) return value <= 0.0
        if (basePackQty <= 0.0 || value <= 0.0) return false
        return abs(value - scalePriceForPack(basePrice, basePackQty)) <= 0.02
    }

    /**
     * Formats a clear, unambiguous pack descriptor for price helpers and profit/loss badges so
     * a `0.5 liter` pack is labelled `"0.5 liter pack"` (or `"500 ml"` when unit is `ml`),
     * NEVER colliding with the base unit `"liter"` (fixing `"Loss ₹49.00/liter • ₹98.00/liter"`).
     */
    fun formatPackUnitDescriptor(
        basePackQty: Double,
        unitLabel: String,
        baseUnit: String,
        isBn: Boolean = false
    ): String {
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val cleanUnit = unitLabel.trim().ifBlank { cleanBase }
        val safeQty = if (basePackQty.isFinite() && basePackQty > 0.0) basePackQty else 1.0

        if (isSubUnitConverted(cleanUnit, cleanBase)) {
            val dispStr = formatDisplayQtyForUnit(safeQty, cleanUnit, cleanBase).ifBlank { "1" }
            return "$dispStr $cleanUnit"
        }

        val isSingle = abs(safeQty - 1.0) <= 1e-4
        if (isSingle) {
            return cleanUnit
        }

        val qtyStr = ProductFormValidator.formatCleanNumber(safeQty).ifBlank { "1" }
        return if (cleanUnit.equals(cleanBase, ignoreCase = true)) {
            if (isBn) "$qtyStr $cleanBase প্যাক" else "$qtyStr $cleanBase pack"
        } else {
            cleanUnit
        }
    }

    /**
     * Formats helper text under Sell ₹ / Cost ₹ / MRP ₹ fields for a variant pack.
     */
    fun formatPackPriceHelper(
        basePackQty: Double,
        unitLabel: String,
        baseUnit: String,
        isBn: Boolean = false
    ): String {
        val descriptor = formatPackUnitDescriptor(basePackQty, unitLabel, baseUnit, isBn)
        return "₹ / $descriptor"
    }

    /**
     * Detects whether a variant's [enteredCost] looks like an accidentally unscaled 1-unit base cost
     * (e.g., `0.5 liter` pack with `Cost ₹114` when base product cost is `₹114/liter`).
     */
    fun isLikelyUnscaledCost(
        enteredCost: Double,
        enteredSell: Double,
        basePackQty: Double,
        baseCostPrice: Double,
        baseSellingPrice: Double
    ): Boolean {
        if (!basePackQty.isFinite() || basePackQty <= 0.0 || abs(basePackQty - 1.0) <= 1e-4) return false
        if (baseCostPrice <= 0.0 || enteredCost <= 0.0) return false
        if (abs(enteredCost - baseCostPrice) > 0.02) return false

        val expectedScaledCost = scalePriceForPack(baseCostPrice, basePackQty)
        if (abs(expectedScaledCost - enteredCost) <= 0.02) return false

        if (enteredSell <= 0.0) return false

        return if (basePackQty < 1.0) {
            val causesFalseLoss = enteredSell + 0.01 < enteredCost && enteredSell >= expectedScaledCost * 0.5
            val sellMatchesScaledRetail = baseSellingPrice > 0.0 &&
                abs(enteredSell - scalePriceForPack(baseSellingPrice, basePackQty)) <
                abs(enteredSell - baseSellingPrice)
            causesFalseLoss || sellMatchesScaledRetail
        } else {
            // Multi-unit pack (e.g. 2 liter pack saved with 1-liter cost):
            // Only flag when selling price clearly reflects multi-unit pricing.
            baseSellingPrice > 0.0 &&
                abs(enteredSell - scalePriceForPack(baseSellingPrice, basePackQty)) <
                abs(enteredSell - baseSellingPrice) &&
                enteredSell >= expectedScaledCost * 0.8
        }
    }

    /**
     * Idempotently scans [products] for saved variants/tiers whose `costPrice` was left unscaled
     * at the product's 1-unit base cost (e.g. `0.5 liter` petrol saved with `costPrice = 114`
     * instead of `57`) and returns only products that actually needed repair.
     */
    fun repairUnscaledVariantCosts(
        products: List<Product>,
        markNeedsSync: Boolean = true
    ): VariantCostRepairReport {
        val repairedProducts = mutableListOf<Product>()
        var repairedVariantCount = 0

        for (product in products) {
            if (product.costPrice <= 0.0) continue
            val rawJson = product.barcodeVariantsJson
            if (rawJson.isBlank() || rawJson.trim() == "[]") continue

            val rawRecords = ProductVariantParser.parseRawJson(rawJson)
            if (rawRecords.isEmpty()) continue

            var productModified = false
            val updatedRecords = rawRecords.map { rec ->
                val qty = rec.effectivePackQty()
                val needsFix = isLikelyUnscaledCost(
                    enteredCost = rec.costPrice,
                    enteredSell = rec.unitPrice,
                    basePackQty = qty,
                    baseCostPrice = product.costPrice,
                    baseSellingPrice = product.sellingPrice
                )
                if (needsFix) {
                    val fixedCost = scalePriceForPack(product.costPrice, qty)
                    productModified = true
                    repairedVariantCount++
                    rec.copy(costPrice = fixedCost)
                } else {
                    rec
                }
            }

            if (productModified) {
                val updatedJson = ProductVariantParser.serializeRawRecords(updatedRecords)
                if (updatedJson != rawJson) {
                    repairedProducts.add(
                        product.copy(
                            barcodeVariantsJson = updatedJson,
                            needsSync = if (markNeedsSync) true else product.needsSync
                        )
                    )
                }
            }
        }

        return VariantCostRepairReport(
            repairedProducts = repairedProducts,
            repairedVariantCount = repairedVariantCount
        )
    }
}
