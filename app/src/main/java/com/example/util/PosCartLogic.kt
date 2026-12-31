package com.example.util

import com.example.data.model.Product
import com.example.ui.model.CartItem
import java.util.Locale
import java.util.UUID
import kotlin.math.floor
import kotlin.math.round

data class InsufficientStockLine(
    val productName: String,
    val availableText: String,
    val neededText: String
)

data class BuyByAmountResult(
    val quantity: Double,
    val actualPrice: Double,
    val targetAmount: Double,
    val changeAmount: Double,
    val shortfallAmount: Double,
    val isDiscreteUnit: Boolean,
    val isAutoMinUnit: Boolean,
    val exactSubtotalToStore: Double?
)

enum class PosCardTapOutcome {
    OPEN_VARIANT_SELECTOR,
    OPEN_QUANTITY_POPUP,
    QUICK_ADD_ONE,
    INCREMENT_EXISTING
}

object PosCartLogic {

    private val KG_UNITS = setOf("kg", "kilogram", "kilograms")
    private val GRAM_UNITS = setOf("g", "gm", "gms", "gram", "grams")
    private val LITER_UNITS = setOf("ltr", "liter", "liters", "litre", "litres", "l")
    private val ML_UNITS = setOf("ml", "milliliter", "milliliters", "millilitre", "millilitres")

    fun isGramOrMlUnit(unitType: String): Boolean {
        val u = unitType.trim().lowercase()
        return u in GRAM_UNITS || u in ML_UNITS
    }

    fun isWeightOrVolumeUnit(unitType: String): Boolean {
        val u = unitType.trim().lowercase()
        if (u.isEmpty()) return false
        return u in KG_UNITS || u in GRAM_UNITS || u in LITER_UNITS || u in ML_UNITS ||
            u.endsWith("kg") || u.endsWith("gm") || u.endsWith("gms") ||
            u.endsWith("gram") || u.endsWith("grams")
    }

    fun isFreeGiftLine(item: CartItem): Boolean {
        return item.id.startsWith("free_gift_", ignoreCase = true) ||
            (item.unitPrice <= 0.0 && item.product.sellingPrice > 0.0)
    }

    fun roundClean(value: Double, decimals: Int = 3): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return round(value * factor) / factor
    }

    fun formatCleanNumber(value: Double): String {
        val clean = roundClean(value, 3)
        return if (clean % 1.0 == 0.0) {
            clean.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
        }
    }

    /**
     * Units like piece, packet, box, bottle and pack stay whole numbers.
     * Weights and volumes keep decimals.
     */
    fun normalizeQuantityForUnit(quantity: Double, unitType: String): Double {
        return if (isWeightOrVolumeUnit(unitType)) {
            roundClean(quantity, 3).coerceAtLeast(0.001)
        } else {
            round(quantity).coerceAtLeast(1.0)
        }
    }

    /**
     * Computes exact quantity from a fixed rupee amount (`exactAmount / unitPrice`) without
     * 3-decimal truncation so `quantity * unitPrice` matches the exact amount with zero ₹0.01 drift.
     * Intended for loose weight/volume units (kg, gm, liter, ml).
     */
    fun computeQuantityForExactAmount(exactAmount: Double, unitPrice: Double): Double {
        if (!exactAmount.isFinite() || !unitPrice.isFinite() || exactAmount <= 0.0 || unitPrice <= 0.0) {
            return 0.0
        }
        return (exactAmount / unitPrice).coerceAtLeast(0.0001)
    }

    /**
     * Unit-aware "Buy by Amount (₹)" calculation:
     * - Loose weight/volume units (kg, gm, liter, ml): keeps exact rupee total with fractional quantity.
     * - Discrete countable units (piece, packet, bottle, box, strip, etc.): rounds DOWN to whole units
     *   and calculates change to return; if targetAmount < unitPrice, auto-selects minimum 1 whole unit
     *   at its full unit price and reports the shortfall.
     */
    fun computeBuyByAmount(
        targetAmount: Double,
        unitPrice: Double,
        unitType: String
    ): BuyByAmountResult? {
        if (!targetAmount.isFinite() || !unitPrice.isFinite() || targetAmount <= 0.0 || unitPrice <= 0.0) {
            return null
        }
        val cleanTarget = BillDiscountCalculator.round2(targetAmount)
        if (cleanTarget <= 0.0) return null

        if (isWeightOrVolumeUnit(unitType)) {
            val exactQty = computeQuantityForExactAmount(cleanTarget, unitPrice)
            return BuyByAmountResult(
                quantity = exactQty,
                actualPrice = cleanTarget,
                targetAmount = cleanTarget,
                changeAmount = 0.0,
                shortfallAmount = 0.0,
                isDiscreteUnit = false,
                isAutoMinUnit = false,
                exactSubtotalToStore = cleanTarget
            )
        }

        val flooredQty = floor((cleanTarget / unitPrice) + 1e-9)
        return if (flooredQty < 1.0) {
            val actualPrice = BillDiscountCalculator.round2(unitPrice)
            val shortfall = BillDiscountCalculator.round2((actualPrice - cleanTarget).coerceAtLeast(0.0))
            BuyByAmountResult(
                quantity = 1.0,
                actualPrice = actualPrice,
                targetAmount = cleanTarget,
                changeAmount = 0.0,
                shortfallAmount = shortfall,
                isDiscreteUnit = true,
                isAutoMinUnit = true,
                exactSubtotalToStore = null
            )
        } else {
            val actualPrice = BillDiscountCalculator.round2(flooredQty * unitPrice)
            val change = BillDiscountCalculator.round2((cleanTarget - actualPrice).coerceAtLeast(0.0))
            BuyByAmountResult(
                quantity = flooredQty,
                actualPrice = actualPrice,
                targetAmount = cleanTarget,
                changeAmount = change,
                shortfallAmount = 0.0,
                isDiscreteUnit = true,
                isAutoMinUnit = false,
                exactSubtotalToStore = null
            )
        }
    }

    /**
     * Formats loose weight/volume quantities into clean scale-friendly strings
     * (e.g. `3.333 kg` -> `"3 kg 333 g"`, `0.5 kg` -> `"500 g"`, `1.25 ltr` -> `"1 L 250 ml"`).
     * Returns null for non-weight/volume units.
     */
    fun formatReadableWeightOrVolume(quantity: Double, unitType: String): String? {
        if (!quantity.isFinite() || quantity <= 0.0) return null
        val u = unitType.trim().lowercase()
        return when {
            u in KG_UNITS -> {
                val totalGrams = round(quantity * 1000.0).toLong().coerceAtLeast(1L)
                val kg = totalGrams / 1000L
                val remG = totalGrams % 1000L
                when {
                    kg == 0L -> "$remG g"
                    remG == 0L -> "$kg kg"
                    else -> "$kg kg $remG g"
                }
            }
            u in LITER_UNITS -> {
                val totalMl = round(quantity * 1000.0).toLong().coerceAtLeast(1L)
                val ltr = totalMl / 1000L
                val remMl = totalMl % 1000L
                when {
                    ltr == 0L -> "$remMl ml"
                    remMl == 0L -> "$ltr L"
                    else -> "$ltr L $remMl ml"
                }
            }
            u in GRAM_UNITS -> {
                val totalGrams = round(quantity).toLong().coerceAtLeast(1L)
                val kg = totalGrams / 1000L
                val remG = totalGrams % 1000L
                when {
                    kg == 0L -> "$remG g"
                    remG == 0L -> "$kg kg"
                    else -> "$kg kg $remG g"
                }
            }
            u in ML_UNITS -> {
                val totalMl = round(quantity).toLong().coerceAtLeast(1L)
                val ltr = totalMl / 1000L
                val remMl = totalMl % 1000L
                when {
                    ltr == 0L -> "$remMl ml"
                    remMl == 0L -> "$ltr L"
                    else -> "$ltr L $remMl ml"
                }
            }
            else -> null
        }
    }

    /**
     * Step logic:
     * - Fixed barcoded pack variants: always step by 1 pack
     * - Normal units: step 1
     * - Gram or ml units: step 100 below 1000, step 250 at/above 1000
     */
    fun nextIncrementQty(
        currentQty: Double,
        unitType: String,
        isFixedPackVariant: Boolean = false
    ): Double {
        if (isFixedPackVariant) {
            return round(currentQty + 1.0).coerceAtLeast(1.0)
        }
        val next = if (isGramOrMlUnit(unitType)) {
            val step = if (currentQty < 1000.0 - 1e-6) 100.0 else 250.0
            currentQty + step
        } else {
            currentQty + 1.0
        }
        return normalizeQuantityForUnit(next, unitType)
    }

    /**
     * Decrement step logic:
     * - Fixed barcoded pack variants: always step by 1 pack
     * - Normal units: step 1
     * - Gram or ml units: step 100 below/at 1000, step 250 above 1000
     * - Returns 0.0 when reaching 0 (or below), signaling line removal.
     */
    fun nextDecrementQty(
        currentQty: Double,
        unitType: String,
        isFixedPackVariant: Boolean = false
    ): Double {
        if (isFixedPackVariant) {
            val nextPack = roundClean(currentQty - 1.0, 3)
            return if (nextPack <= 1e-6) 0.0 else round(nextPack).coerceAtLeast(1.0)
        }
        val step = if (isGramOrMlUnit(unitType)) {
            if (currentQty > 1000.0 + 1e-6) 250.0 else 100.0
        } else {
            1.0
        }
        val next = roundClean(currentQty - step, 3)
        return if (next <= 1e-6) 0.0 else normalizeQuantityForUnit(next, unitType)
    }

    /**
     * Whether tapping a product NOT yet in the bill should open the quantity popup
     * (secondary unit, bulk pricing, or weight/volume unit).
     */
    fun shouldOpenQuantityPopup(product: Product): Boolean {
        val hasSecondaryUnit = product.secondaryUnitType.isNotBlank() && product.secondaryUnitRatio > 1.0
        val hasBulkPricing = (product.bulkQuantity > 0.0 && product.bulkPrice > 0.0) ||
            product.bulkUnitType.isNotBlank() ||
            ProductVariantParser.parseExtraBulkTiers(product).isNotEmpty()
        val hasWeightOrVolume = isWeightOrVolumeUnit(product.unitType) || isWeightOrVolumeUnit(product.secondaryUnitType)
        return hasSecondaryUnit || hasBulkPricing || hasWeightOrVolume
    }

    /**
     * Plain product quick-add unit:
     * Base unit, EXCEPT if the product has box pricing or its base unit is 'box', quick-add unit is 'piece'.
     * Products that store a non-box secondary unit price in `boxPrice` (e.g., Maggi packet + multipack)
     * keep their base unit (`packet`).
     */
    fun resolveQuickAddUnit(product: Product): String {
        val hasSecondaryNonBox = product.secondaryUnitType.isNotBlank() &&
            product.secondaryUnitRatio > 1.0 &&
            !product.secondaryUnitType.trim().equals("box", ignoreCase = true)
        val hasBoxPricing = product.piecesPerBox > 0 || (product.boxPrice > 0.0 && !hasSecondaryNonBox)
        val isBoxBase = product.unitType.trim().equals("box", ignoreCase = true)
        return if (hasBoxPricing || isBoxBase) {
            "piece"
        } else {
            product.unitType.trim().ifBlank { "piece" }
        }
    }

    /**
     * Determines what happens when tapping the "+ Add" button on a POS product card:
     * - Already in cart -> increment existing line
     * - Has barcode variants -> open Variant Selector
     * - Everything else (plain, secondary unit, bulk, box, weight/volume) -> quick-add 1 base unit immediately
     */
    fun resolveAddButtonOutcome(
        product: Product,
        hasVariants: Boolean,
        isAlreadyInCart: Boolean
    ): PosCardTapOutcome {
        return when {
            isAlreadyInCart -> PosCardTapOutcome.INCREMENT_EXISTING
            hasVariants -> PosCardTapOutcome.OPEN_VARIANT_SELECTOR
            else -> PosCardTapOutcome.QUICK_ADD_ONE
        }
    }

    /**
     * Determines what happens when tapping the product card body (outside "+ Add", "-", "+", photo):
     * - Already in cart -> open Quick Presets / Quantity modal to edit that line
     * - Has barcode variants -> open Variant Selector
     * - Multi-unit (secondary, bulk, box tiers) or weight/volume product -> open Quick Presets / Quantity modal
     * - Plain single-unit product not yet in cart -> quick-add 1 base unit immediately
     */
    fun resolveProductCardOutcome(
        product: Product,
        hasVariants: Boolean,
        isAlreadyInCart: Boolean
    ): PosCardTapOutcome {
        return when {
            isAlreadyInCart -> PosCardTapOutcome.OPEN_QUANTITY_POPUP
            hasVariants -> PosCardTapOutcome.OPEN_VARIANT_SELECTOR
            shouldOpenQuantityPopup(product) || getSelectableUnits(product).size > 1 ->
                PosCardTapOutcome.OPEN_QUANTITY_POPUP
            else -> PosCardTapOutcome.QUICK_ADD_ONE
        }
    }

    fun resolveSecondaryGramOrMlRatio(product: Product): Double {
        val secLower = product.secondaryUnitType.trim().lowercase()
        val baseLower = product.unitType.trim().lowercase()
        if ((baseLower in KG_UNITS && secLower in GRAM_UNITS) ||
            (baseLower in LITER_UNITS && secLower in ML_UNITS)
        ) {
            return if (product.secondaryUnitRatio > 1.0) product.secondaryUnitRatio else 1000.0
        }
        return 1000.0
    }

    /**
     * Resolves a configured Bulk / Pack Tier (primary or extra) matching [variantBarcode] or [unitType].
     */
    fun resolveBulkTier(
        product: Product,
        unitType: String = "",
        variantBarcode: String = ""
    ): ProductVariantRecord? {
        val tiers = ProductVariantParser.parseBulkTiers(product)
        if (tiers.isEmpty()) return null
        val cleanCode = variantBarcode.trim()
        if (cleanCode.isNotEmpty()) {
            tiers.firstOrNull { it.barcode.equals(cleanCode, ignoreCase = true) }?.let { return it }
        }
        val cleanUnit = unitType.trim()
        if (cleanUnit.isEmpty()) return null
        // 1. Exact key match (`packet (0.5 kg)`) takes priority when multiple tiers share a unit label
        tiers.firstOrNull { tier ->
            ProductVariantParser.formatBulkTierUnitKey(tier, product.unitType).equals(cleanUnit, ignoreCase = true)
        }?.let { return it }
        // 2. Direct unitLabel or display name match
        return tiers.firstOrNull { tier ->
            tier.unitLabel.equals(cleanUnit, ignoreCase = true) ||
                tier.name.equals(cleanUnit, ignoreCase = true)
        }
    }

    /**
     * Returns true when [unitType] corresponds to either the primary or any extra bulk/pack tier.
     */
    fun isBulkTierUnit(product: Product, unitType: String): Boolean {
        if (unitType.isBlank()) return false
        return resolveBulkTier(product, unitType = unitType) != null
    }

    /**
     * Resolves the selectable unit string for a given [tier] consistent with [getSelectableUnits].
     */
    fun resolveSelectableUnitForBulkTier(product: Product, tier: ProductVariantRecord): String {
        val primary = product.unitType.trim().ifBlank { "piece" }
        val tierUnit = tier.unitLabel.trim().ifBlank { tier.name.trim() }
        if (tier.isPrimaryBulk && product.bulkUnitType.isNotBlank()) {
            return product.bulkUnitType.trim()
        }
        val baseUnits = mutableSetOf<String>()
        baseUnits.add(primary.lowercase())
        if (primary.equals("box", ignoreCase = true)) baseUnits.add("piece")
        if (product.secondaryUnitType.isNotBlank() && product.secondaryUnitRatio > 1.0) {
            baseUnits.add(product.secondaryUnitType.trim().lowercase())
        }
        if (product.piecesPerBox > 0 && product.boxPrice > 0.0) baseUnits.add("box")
        if (product.bulkUnitType.isNotBlank() && product.bulkQuantity > 0.0 && product.bulkPrice > 0.0) {
            baseUnits.add(product.bulkUnitType.trim().lowercase())
        }
        val extras = ProductVariantParser.parseExtraBulkTiers(product)
        for (extra in extras) {
            val u = extra.unitLabel.trim().ifBlank { extra.name.trim() }
            val chosen = if (u.isNotBlank() && baseUnits.add(u.lowercase())) {
                u
            } else {
                ProductVariantParser.formatBulkTierUnitKey(extra, primary)
            }
            if (extra == tier ||
                (extra.barcode.isNotBlank() && extra.barcode.equals(tier.barcode, ignoreCase = true)) ||
                (extra.unitLabel.equals(tier.unitLabel, ignoreCase = true) &&
                    kotlin.math.abs(extra.effectivePackQty() - tier.effectivePackQty()) < 1e-4)
            ) {
                return chosen
            }
        }
        return tierUnit.ifBlank { primary }
    }

    /**
     * How many base units (`product.unitType`) equal 1.0 of `unitType` (or scanned [variantBarcode]).
     * - Converting qty in `unitType` to base unit: qty * toBaseMultiplier
     * - Converting baseQty back to `unitType`: baseQty / toBaseMultiplier
     *   - Bulk unit: baseQty / bulkQuantity
     *   - Barcode variant with `packQty` (e.g., 0.5 kg pouch on a kg product): deducts `qty * 0.5` kg
     *   - Gram or ml on a kg or L product: baseQty / (1 / secondaryRatio) == baseQty * secondaryRatio
     */
    fun toBaseMultiplier(product: Product, unitType: String, variantBarcode: String = ""): Double {
        val cleanCode = variantBarcode.trim()
        if (cleanCode.isNotEmpty()) {
            ProductVariantParser.findMatchingRecord(product, variantBarcode = cleanCode)?.let { rec ->
                if (rec.isSecondaryTier) {
                    return if (product.secondaryUnitRatio > 0.0) product.secondaryUnitRatio else rec.effectivePackQty()
                }
                return ProductVariantParser.resolveEffectivePackQty(product, rec)
            }
        }

        val unit = unitType.trim()
        val primary = product.unitType.trim()
        if (unit.isEmpty() || unit.equals(primary, ignoreCase = true)) {
            return 1.0
        }

        val unitLower = unit.lowercase()
        val primaryLower = primary.lowercase()

        if (primaryLower in KG_UNITS && unitLower in GRAM_UNITS) {
            return 1.0 / resolveSecondaryGramOrMlRatio(product)
        }
        if (primaryLower in LITER_UNITS && unitLower in ML_UNITS) {
            return 1.0 / resolveSecondaryGramOrMlRatio(product)
        }
        if (primaryLower in GRAM_UNITS && unitLower in KG_UNITS) {
            return if (product.secondaryUnitType.trim().lowercase() in KG_UNITS && product.secondaryUnitRatio > 1.0) {
                product.secondaryUnitRatio
            } else 1000.0
        }
        if (primaryLower in ML_UNITS && unitLower in LITER_UNITS) {
            return if (product.secondaryUnitType.trim().lowercase() in LITER_UNITS && product.secondaryUnitRatio > 1.0) {
                product.secondaryUnitRatio
            } else 1000.0
        }

        if (product.bulkUnitType.isNotBlank() &&
            unit.equals(product.bulkUnitType.trim(), ignoreCase = true) &&
            product.bulkQuantity > 0.0
        ) {
            return product.bulkQuantity
        }

        // Extra bulk / pack tiers (e.g., "packet (0.5 kg)", "sack", "tin")
        resolveBulkTier(product, unitType = unit)?.let { tier ->
            val q = tier.effectivePackQty()
            if (q > 0.0) return q
        }

        if (unitLower == "box") {
            if (product.secondaryUnitType.trim().equals("box", ignoreCase = true) && product.secondaryUnitRatio > 0.0) {
                return product.secondaryUnitRatio
            }
            if (product.piecesPerBox > 0) {
                return product.piecesPerBox.toDouble()
            }
        }

        if (product.secondaryUnitType.isNotBlank() &&
            unit.equals(product.secondaryUnitType.trim(), ignoreCase = true) &&
            product.secondaryUnitRatio > 0.0
        ) {
            return product.secondaryUnitRatio
        }

        if (primaryLower == "box" && unitLower == "piece" && product.piecesPerBox > 0) {
            return 1.0 / product.piecesPerBox.toDouble()
        }

        // Fallback: match barcode variant record by unitLabel or name
        ProductVariantParser.findMatchingRecord(product, unitType = unit)?.let { rec ->
            return ProductVariantParser.resolveEffectivePackQty(product, rec)
        }

        return 1.0
    }

    fun getSelectableUnits(product: Product): List<String> {
        val result = mutableListOf<String>()
        fun addUnique(u: String): Boolean {
            val trimmed = u.trim()
            if (trimmed.isNotBlank() && result.none { it.equals(trimmed, ignoreCase = true) }) {
                result.add(trimmed)
                return true
            }
            return false
        }

        val primary = product.unitType.trim().ifBlank { "piece" }
        addUnique(primary)
        if (primary.equals("box", ignoreCase = true)) {
            addUnique("piece")
        }
        if (product.secondaryUnitType.isNotBlank() && product.secondaryUnitRatio > 1.0) {
            addUnique(product.secondaryUnitType)
        }
        if (product.piecesPerBox > 0 && product.boxPrice > 0.0) {
            addUnique("box")
        }
        if (product.bulkUnitType.isNotBlank() && product.bulkQuantity > 0.0 && product.bulkPrice > 0.0) {
            addUnique(product.bulkUnitType)
        }
        // Extra bulk / pack tiers stored in barcodeVariantsJson
        for (tier in ProductVariantParser.parseExtraBulkTiers(product)) {
            val tierUnit = tier.unitLabel.trim().ifBlank { tier.name.trim() }
            if (!addUnique(tierUnit)) {
                addUnique(ProductVariantParser.formatBulkTierUnitKey(tier, primary))
            }
        }
        return result
    }

    fun resolveRetailUnitPrice(product: Product, unitType: String): Double {
        val unit = unitType.trim()
        val primary = product.unitType.trim()
        val unitLower = unit.lowercase()
        val primaryLower = primary.lowercase()

        if (product.bulkUnitType.isNotBlank() &&
            unit.equals(product.bulkUnitType.trim(), ignoreCase = true) &&
            product.bulkPrice > 0.0
        ) {
            return product.bulkPrice
        }

        resolveBulkTier(product, unitType = unit)?.let { tier ->
            if (tier.unitPrice > 0.0) return tier.unitPrice
        }

        if (unitLower == "box" && product.boxPrice > 0.0) {
            return product.boxPrice
        }

        if ((primaryLower in KG_UNITS && unitLower in GRAM_UNITS) ||
            (primaryLower in LITER_UNITS && unitLower in ML_UNITS)
        ) {
            return product.sellingPrice / resolveSecondaryGramOrMlRatio(product)
        }

        if ((primaryLower in GRAM_UNITS && unitLower in KG_UNITS) ||
            (primaryLower in ML_UNITS && unitLower in LITER_UNITS)
        ) {
            return product.sellingPrice * toBaseMultiplier(product, unit)
        }

        if (product.secondaryUnitType.isNotBlank() &&
            unit.equals(product.secondaryUnitType.trim(), ignoreCase = true) &&
            !unit.equals(primary, ignoreCase = true)
        ) {
            return when {
                product.boxPrice > 0.0 -> product.boxPrice
                product.secondaryUnitRatio > 0.0 -> product.sellingPrice * product.secondaryUnitRatio
                else -> product.sellingPrice
            }
        }

        return product.sellingPrice
    }

    fun resolveWholesaleUnitPrice(product: Product, unitType: String): Double? {
        if (product.wholesalePrice <= 0.0) return null
        val unit = unitType.trim()
        val primary = product.unitType.trim()
        val unitLower = unit.lowercase()
        val primaryLower = primary.lowercase()

        if (primaryLower == "box" && unitLower == "piece") {
            return product.wholesalePrice
        }

        val factor = toBaseMultiplier(product, unit)
        return roundClean(product.wholesalePrice * factor, 4)
    }

    fun resolveEffectiveUnitPrice(
        product: Product,
        unitType: String,
        isWholesale: Boolean
    ): Double {
        if (isWholesale) {
            resolveWholesaleUnitPrice(product, unitType)?.let { return it }
        }
        return resolveRetailUnitPrice(product, unitType)
    }

    fun convertMergedQuantity(
        existingQty: Double,
        existingUnit: String,
        addQty: Double,
        addUnit: String,
        product: Product
    ): Double {
        if (existingUnit.equals(addUnit, ignoreCase = true)) {
            return normalizeQuantityForUnit(existingQty + addQty, existingUnit)
        }
        val existingBase = existingQty * toBaseMultiplier(product, existingUnit)
        val addBase = addQty * toBaseMultiplier(product, addUnit)
        val totalBase = existingBase + addBase
        val targetMultiplier = toBaseMultiplier(product, existingUnit)
        val converted = if (targetMultiplier > 0.0) totalBase / targetMultiplier else (existingQty + addQty)
        return normalizeQuantityForUnit(converted, existingUnit)
    }

    /**
     * Enforces one bill line per product (except barcode variants and free-gift lines).
     * Never blocks adding because stock is 0 or low.
     */
    fun addOrMergeItem(
        cartItems: MutableList<CartItem>,
        product: Product,
        unitType: String,
        quantity: Double,
        variantUnitPrice: Double? = null,
        costPriceOverride: Double? = null,
        mrpOverride: Double? = null,
        variantBarcode: String = "",
        isGlobalWholesaleMode: Boolean = false,
        exactSubtotal: Double? = null
    ): CartItem {
        val cleanVariant = variantBarcode.trim()
        val cleanExact = exactSubtotal?.takeIf { it.isFinite() && it > 0.0 }?.let { BillDiscountCalculator.round2(it) }
        val existingIdx = when {
            cleanVariant.isNotBlank() -> {
                cartItems.indexOfFirst {
                    it.product.id == product.id &&
                        it.variantBarcode.equals(cleanVariant, ignoreCase = true) &&
                        !isFreeGiftLine(it)
                }
            }
            variantUnitPrice != null -> {
                cartItems.indexOfFirst {
                    it.product.id == product.id &&
                        it.variantBarcode.isBlank() &&
                        it.unitType.equals(unitType, ignoreCase = true) &&
                        !isFreeGiftLine(it)
                }
            }
            else -> {
                cartItems.indexOfFirst {
                    it.product.id == product.id &&
                        it.variantBarcode.isBlank() &&
                        !isFreeGiftLine(it)
                }
            }
        }

        if (existingIdx >= 0) {
            val existing = cartItems[existingIdx]
            val resolvedCost = when {
                existing.costPrice > 0.0 -> existing.costPrice
                costPriceOverride != null && costPriceOverride > 0.0 -> costPriceOverride
                else -> SaleCostCalculator.resolveUnitCost(product, existing.unitType, existing.variantBarcode)
            }
            val updated = if (cleanExact != null && existing.unitPrice > 0.0 && isWeightOrVolumeUnit(existing.unitType)) {
                val mergedExact = BillDiscountCalculator.round2(existing.subtotal + cleanExact)
                val mergedQty = computeQuantityForExactAmount(mergedExact, existing.unitPrice)
                existing.copy(
                    quantity = mergedQty,
                    costPrice = resolvedCost,
                    exactSubtotal = mergedExact
                )
            } else {
                val addQuantityResolved = if (cleanExact != null && existing.unitPrice > 0.0 && !isWeightOrVolumeUnit(unitType)) {
                    computeBuyByAmount(cleanExact, resolveEffectiveUnitPrice(product, unitType, existing.isWholesaleApplied), unitType)?.quantity
                        ?: normalizeQuantityForUnit(quantity, unitType)
                } else {
                    quantity
                }
                val newQty = if (cleanVariant.isNotBlank()) {
                    normalizeQuantityForUnit(existing.quantity + addQuantityResolved, existing.unitType)
                } else {
                    convertMergedQuantity(
                        existingQty = existing.quantity,
                        existingUnit = existing.unitType,
                        addQty = addQuantityResolved,
                        addUnit = unitType,
                        product = product
                    )
                }
                existing.copy(
                    quantity = newQty,
                    costPrice = resolvedCost,
                    exactSubtotal = null
                )
            }
            cartItems[existingIdx] = updated
            return updated
        } else {
            val matchedVariant = if (cleanVariant.isNotBlank()) {
                ProductVariantParser.findMatchingRecord(product, variantBarcode = cleanVariant)
            } else null
            val matchedBulk = resolveBulkTier(product, unitType = unitType, variantBarcode = cleanVariant)
            val wholesaleApplied = cleanVariant.isBlank() && isGlobalWholesaleMode && product.wholesalePrice > 0.0
            val resolvedPrice = if (cleanVariant.isNotBlank() && variantUnitPrice != null) {
                variantUnitPrice
            } else {
                resolveEffectiveUnitPrice(product, unitType, wholesaleApplied)
            }
            val allowExactAmount = cleanExact != null && resolvedPrice > 0.0 && isWeightOrVolumeUnit(unitType)
            val cleanQty = when {
                allowExactAmount -> computeQuantityForExactAmount(cleanExact!!, resolvedPrice)
                cleanExact != null && resolvedPrice > 0.0 -> {
                    computeBuyByAmount(cleanExact, resolvedPrice, unitType)?.quantity
                        ?: normalizeQuantityForUnit(quantity, unitType)
                }
                else -> normalizeQuantityForUnit(quantity, unitType)
            }
            val resolvedCost = if (costPriceOverride != null && costPriceOverride > 0.0) {
                costPriceOverride
            } else {
                SaleCostCalculator.resolveUnitCost(product, unitType, cleanVariant)
            }
            val resolvedMrp = when {
                mrpOverride != null && mrpOverride > 0.0 -> mrpOverride
                matchedVariant != null && matchedVariant.mrp > 0.0 -> matchedVariant.mrp
                matchedBulk != null && matchedBulk.mrp > 0.0 -> matchedBulk.mrp
                unitType.equals("box", ignoreCase = true) && product.boxMrp > 0.0 -> product.boxMrp
                else -> product.mrp
            }
            val isBulkApplied = (matchedBulk != null && matchedBulk.unitPrice > 0.0) ||
                (cleanVariant.isBlank() && product.bulkUnitType.isNotBlank() &&
                    unitType.equals(product.bulkUnitType.trim(), ignoreCase = true) && product.bulkPrice > 0.0)
            val created = CartItem(
                id = UUID.randomUUID().toString(),
                product = product,
                unitType = unitType,
                quantity = cleanQty,
                unitPrice = resolvedPrice,
                costPrice = resolvedCost,
                mrp = resolvedMrp,
                variantBarcode = cleanVariant,
                isWholesaleApplied = wholesaleApplied,
                isBoxApplied = cleanVariant.isBlank() && unitType.equals("box", ignoreCase = true) && product.boxPrice > 0.0,
                isBulkApplied = isBulkApplied,
                exactSubtotal = if (allowExactAmount) cleanExact else null
            )
            cartItems.add(created)
            return created
        }
    }

    /**
     * Updates an existing cart line in-place by its unique [lineId] so editing from the cart
     * never adds a duplicate line.
     */
    fun replaceCartLineById(
        cartItems: MutableList<CartItem>,
        lineId: String,
        updatedItem: CartItem
    ): Boolean {
        val idx = cartItems.indexOfFirst { it.id == lineId }
        if (idx < 0) return false
        cartItems[idx] = updatedItem.copy(id = lineId)
        return true
    }

    /**
     * Checks stock at Pay time (grouped by product in base units).
     */
    fun findInsufficientStockLines(
        cartItems: List<CartItem>,
        productMap: Map<String, Product>,
        isBn: Boolean = false
    ): List<InsufficientStockLine> {
        val grouped = cartItems.groupBy { it.product.id }
        val shortages = mutableListOf<InsufficientStockLine>()
        for ((productId, lines) in grouped) {
            val product = productMap[productId] ?: lines.first().product
            val neededBase = roundClean(
                lines.sumOf { line ->
                    val factor = toBaseMultiplier(product, line.unitType, line.variantBarcode)
                    line.quantity * factor
                },
                3
            )
            val availableBase = product.currentStock.coerceAtLeast(0.0)
            if (neededBase > availableBase + 1e-6) {
                val baseUnit = product.unitType.ifBlank { "piece" }
                val name = if (isBn && product.nameBn.isNotBlank()) {
                    product.nameBn
                } else {
                    product.nameEn.ifBlank { product.nameBn }
                }
                shortages.add(
                    InsufficientStockLine(
                        productName = name,
                        availableText = "${formatCleanNumber(availableBase)} $baseUnit",
                        neededText = "${formatCleanNumber(neededBase)} $baseUnit"
                    )
                )
            }
        }
        return shortages
    }
}
