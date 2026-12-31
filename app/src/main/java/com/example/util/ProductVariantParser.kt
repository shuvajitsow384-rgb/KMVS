package com.example.util

import com.example.data.model.Product
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.Locale
import kotlin.math.abs

/**
 * Single source of truth for parsing and serializing [Product.barcodeVariantsJson],
 * supporting both:
 *  - Regular Barcode Variants (`tierType = "VARIANT"`, default for legacy JSON entries)
 *    with optional `packQty` (base-unit stock deduction multiplier) and `unitLabel`.
 *  - Multi-tier Bulk / Pack Sizes (`tierType = "BULK"`) with optional `barcode` and `mrp`.
 *
 * Uses Moshi so all logic runs identically in Android runtime and pure JVM unit tests.
 */
data class ProductVariantRecord(
    val barcode: String = "",
    val name: String = "",
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val mrp: Double = 0.0,
    val packQty: Double = 1.0,
    val unitLabel: String = "",
    val tierType: String = ProductVariantParser.TIER_TYPE_VARIANT,
    val isPrimaryBulk: Boolean = false
) {
    val isBulkTier: Boolean
        get() = tierType.equals(ProductVariantParser.TIER_TYPE_BULK, ignoreCase = true)

    val isSecondaryTier: Boolean
        get() = tierType.equals(ProductVariantParser.TIER_TYPE_SECONDARY, ignoreCase = true)

    fun effectiveUnitType(fallbackBaseUnit: String): String {
        return when {
            unitLabel.isNotBlank() -> unitLabel.trim()
            name.isNotBlank() -> name.trim()
            else -> fallbackBaseUnit.trim().ifBlank { "piece" }
        }
    }

    fun effectivePackQty(): Double {
        return if (packQty.isFinite() && packQty > 0.0) packQty else 1.0
    }
}

object ProductVariantParser {

    const val TIER_TYPE_VARIANT = "VARIANT"
    const val TIER_TYPE_BULK = "BULK"
    const val TIER_TYPE_SECONDARY = "SECONDARY"

    private val moshi: Moshi = Moshi.Builder().build()
    private val listOfMapsType = Types.newParameterizedType(
        List::class.java,
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )
    private val listAdapter = moshi.adapter<List<Map<String, Any?>>>(listOfMapsType)

    private fun parseDouble(value: Any?, fallback: Double = 0.0): Double {
        val parsed = when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        } ?: return fallback
        return if (parsed.isFinite()) parsed else fallback
    }

    private fun parseBoolean(value: Any?, fallback: Boolean = false): Boolean {
        return when (value) {
            is Boolean -> value
            is String -> value.trim().equals("true", ignoreCase = true)
            is Number -> value.toInt() != 0
            else -> fallback
        }
    }

    fun parseRawJson(jsonStr: String?): List<ProductVariantRecord> {
        if (jsonStr.isNullOrBlank() || jsonStr.trim() == "[]") return emptyList()
        return try {
            val rawList = listAdapter.fromJson(jsonStr).orEmpty()
            buildList {
                for (obj in rawList) {
                    val barcode = obj["barcode"]?.toString()?.trim().orEmpty()
                    val name = obj["name"]?.toString()?.trim().orEmpty()
                    val unitPrice = parseDouble(obj["unitPrice"], 0.0)
                    val costPrice = parseDouble(obj["costPrice"], 0.0)
                    val mrp = parseDouble(obj["mrp"], 0.0)
                    val rawPackQty = parseDouble(obj["packQty"], 0.0)
                    val packQty = if (rawPackQty > 0.0) rawPackQty else 1.0
                    val unitLabel = obj["unitLabel"]?.toString()?.trim().orEmpty()
                    val tierTypeRaw = obj["tierType"]?.toString()?.trim().orEmpty()
                    val tierType = when {
                        tierTypeRaw.equals(TIER_TYPE_BULK, ignoreCase = true) -> TIER_TYPE_BULK
                        tierTypeRaw.equals(TIER_TYPE_SECONDARY, ignoreCase = true) -> TIER_TYPE_SECONDARY
                        else -> TIER_TYPE_VARIANT
                    }
                    val isPrimaryBulk = parseBoolean(obj["isPrimaryBulk"], false)

                    if (name.isBlank() && barcode.isBlank() && unitPrice <= 0.0 && unitLabel.isBlank()) continue
                    add(
                        ProductVariantRecord(
                            barcode = barcode,
                            name = name,
                            unitPrice = unitPrice,
                            costPrice = costPrice,
                            mrp = mrp,
                            packQty = packQty,
                            unitLabel = unitLabel,
                            tierType = tierType,
                            isPrimaryBulk = isPrimaryBulk
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun resolveEffectivePackQty(product: Product, rec: ProductVariantRecord): Double {
        val rawQty = rec.effectivePackQty()
        if (abs(rawQty - 1.0) > 1e-4) {
            return rawQty
        }
        if (rec.isSecondaryTier && product.secondaryUnitRatio > 0.0) {
            return product.secondaryUnitRatio
        }
        if (rec.isBulkTier && rec.isPrimaryBulk && product.bulkQuantity > 0.0) {
            return product.bulkQuantity
        }
        if (rec.unitLabel.isBlank() && !rec.isSecondaryTier) {
            BarcodeVariantPrintHelper.inferLegacyPackQtyFromName(rec.name, product)?.let { return it }
        }
        return rawQty
    }

    /**
     * Returns regular Barcode Variants (`tierType == "VARIANT"`, including all legacy entries)
     * with sensible fallback prices resolved against [product].
     */
    fun parseBarcodeVariants(product: Product): List<ProductVariantRecord> {
        return parseRawJson(product.barcodeVariantsJson)
            .filter { !it.isBulkTier && !it.isSecondaryTier }
            .map { rec ->
                val resolvedQty = resolveEffectivePackQty(product, rec)
                val resolvedPrice = if (rec.unitPrice > 0.0) rec.unitPrice else product.sellingPrice
                val unscaledCost = VariantPackSizeHelper.isLikelyUnscaledCost(
                    enteredCost = rec.costPrice,
                    enteredSell = resolvedPrice,
                    basePackQty = resolvedQty,
                    baseCostPrice = product.costPrice,
                    baseSellingPrice = product.sellingPrice
                )
                val resolvedCost = when {
                    !unscaledCost && rec.costPrice > 0.0 -> rec.costPrice
                    product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * resolvedQty, 4)
                    else -> 0.0
                }
                val resolvedMrp = if (rec.mrp > 0.0) rec.mrp else product.mrp
                rec.copy(
                    unitPrice = resolvedPrice,
                    costPrice = resolvedCost,
                    mrp = resolvedMrp,
                    packQty = resolvedQty
                )
            }
    }

    /**
     * Returns all configured Bulk / Pack Tiers in display order:
     *  - Tier #1 from `product.bulkUnitType / bulkQuantity / bulkPrice` (if present),
     *    enriched with optional `barcode` and `mrp` from any matching `isPrimaryBulk` JSON entry.
     *  - Followed by any extra `tierType == "BULK"` tiers stored in `product.barcodeVariantsJson`.
     */
    fun parseBulkTiers(product: Product): List<ProductVariantRecord> {
        val bulkJsonEntries = parseRawJson(product.barcodeVariantsJson).filter { it.isBulkTier }
        val result = mutableListOf<ProductVariantRecord>()
        val consumedIndices = mutableSetOf<Int>()

        val primaryUnit = product.bulkUnitType.trim()
        val hasPrimaryBulk = primaryUnit.isNotEmpty() || product.bulkQuantity > 0.0 || product.bulkPrice > 0.0
        if (hasPrimaryBulk) {
            val matchingIdx = bulkJsonEntries.indexOfFirst { entry ->
                entry.isPrimaryBulk ||
                    (primaryUnit.isNotEmpty() &&
                        entry.effectiveUnitType(primaryUnit).equals(primaryUnit, ignoreCase = true) &&
                        abs(entry.effectivePackQty() - product.bulkQuantity) < 1e-4)
            }
            val meta = if (matchingIdx >= 0) {
                consumedIndices.add(matchingIdx)
                bulkJsonEntries[matchingIdx]
            } else null

            val resolvedQty = if (product.bulkQuantity > 0.0) product.bulkQuantity else (meta?.effectivePackQty() ?: 1.0)
            val resolvedUnit = primaryUnit.ifBlank { meta?.unitLabel.orEmpty() }
            val resolvedPrice = if (product.bulkPrice > 0.0) product.bulkPrice else (meta?.unitPrice ?: 0.0)
            val resolvedCost = when {
                (meta?.costPrice ?: 0.0) > 0.0 -> meta!!.costPrice
                product.costPrice > 0.0 && resolvedQty > 0.0 -> PosCartLogic.roundClean(product.costPrice * resolvedQty, 4)
                else -> 0.0
            }
            result.add(
                ProductVariantRecord(
                    barcode = meta?.barcode.orEmpty(),
                    name = meta?.name?.takeIf { it.isNotBlank() } ?: resolvedUnit,
                    unitPrice = resolvedPrice,
                    costPrice = resolvedCost,
                    mrp = meta?.mrp ?: 0.0,
                    packQty = resolvedQty,
                    unitLabel = resolvedUnit,
                    tierType = TIER_TYPE_BULK,
                    isPrimaryBulk = true
                )
            )
        }

        bulkJsonEntries.forEachIndexed { idx, entry ->
            if (idx !in consumedIndices && !entry.isPrimaryBulk) {
                val resolvedQty = entry.effectivePackQty()
                val resolvedUnit = entry.unitLabel.ifBlank { entry.name }
                val resolvedCost = when {
                    entry.costPrice > 0.0 -> entry.costPrice
                    product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * resolvedQty, 4)
                    else -> 0.0
                }
                result.add(
                    entry.copy(
                        name = entry.name.ifBlank { resolvedUnit },
                        unitLabel = resolvedUnit,
                        packQty = resolvedQty,
                        costPrice = resolvedCost,
                        tierType = TIER_TYPE_BULK,
                        isPrimaryBulk = false
                    )
                )
            }
        }

        return result
    }

    /**
     * Returns only extra bulk tiers (index >= 1, stored in `barcodeVariantsJson`) with valid qty & price.
     */
    fun parseExtraBulkTiers(product: Product): List<ProductVariantRecord> {
        val all = parseBulkTiers(product)
        val hasPrimary = product.bulkUnitType.isNotBlank() || product.bulkQuantity > 0.0 || product.bulkPrice > 0.0
        val extra = if (hasPrimary && all.isNotEmpty()) all.drop(1) else all
        return extra.filter { it.unitLabel.isNotBlank() && it.packQty > 0.0 && it.unitPrice > 0.0 }
    }

    /**
     * Returns the Secondary Packaging metadata record stored in `barcodeVariantsJson` (if any),
     * enriched with `product.secondaryUnitType`, `secondaryUnitRatio`, and resolved pack price.
     */
    fun parseSecondaryPackagingRecord(product: Product): ProductVariantRecord? {
        val raw = parseRawJson(product.barcodeVariantsJson).firstOrNull { it.isSecondaryTier } ?: return null
        val secUnit = product.secondaryUnitType.trim().ifBlank { raw.unitLabel.trim().ifBlank { raw.name.trim() } }
        val ratio = when {
            product.secondaryUnitRatio > 0.0 -> product.secondaryUnitRatio
            raw.packQty > 0.0 -> raw.packQty
            else -> 1.0
        }
        val resolvedPackPrice = resolveSecondaryPackPrice(product, raw.unitPrice, ratio)
        val resolvedCost = when {
            product.costPrice > 0.0 && ratio > 0.0 -> PosCartLogic.roundClean(product.costPrice * ratio, 4)
            raw.costPrice > 0.0 -> raw.costPrice
            else -> 0.0
        }
        val resolvedMrp = when {
            raw.mrp > 0.0 -> raw.mrp
            product.mrp > 0.0 && ratio > 0.0 -> PosCartLogic.roundClean(product.mrp * ratio, 2)
            else -> resolvedPackPrice
        }
        return raw.copy(
            name = raw.name.ifBlank { secUnit.ifBlank { "Secondary Pack" } },
            unitLabel = secUnit,
            packQty = ratio,
            unitPrice = resolvedPackPrice,
            costPrice = resolvedCost,
            mrp = resolvedMrp,
            tierType = TIER_TYPE_SECONDARY,
            isPrimaryBulk = false
        )
    }

    fun parseSecondaryBarcode(product: Product): String {
        return parseSecondaryPackagingRecord(product)?.barcode?.trim().orEmpty()
    }

    fun resolveSecondaryPackPrice(
        product: Product,
        fallbackRecordPrice: Double = 0.0,
        ratioOverride: Double = product.secondaryUnitRatio
    ): Double {
        val secUnit = product.secondaryUnitType.trim()
        val hasSeparateBoxTier = product.piecesPerBox > 0 && !secUnit.equals("box", ignoreCase = true)
        val secondaryBoxPrice = if (!hasSeparateBoxTier && product.boxPrice > 0.0) product.boxPrice else 0.0
        val effectiveRatio = if (ratioOverride > 0.0) ratioOverride else 1.0
        return when {
            secondaryBoxPrice > 0.0 -> secondaryBoxPrice
            fallbackRecordPrice > 0.0 -> fallbackRecordPrice
            product.sellingPrice > 0.0 -> PosCartLogic.roundClean(product.sellingPrice * effectiveRatio, 2)
            else -> 0.0
        }
    }

    /**
     * Finds a matching variant or bulk tier record by [variantBarcode] first, or by [unitType] label.
     */
    fun findMatchingRecord(
        product: Product,
        variantBarcode: String = "",
        unitType: String = ""
    ): ProductVariantRecord? {
        val cleanCode = variantBarcode.trim()
        val cleanUnit = unitType.trim()
        val raw = parseRawJson(product.barcodeVariantsJson)

        if (cleanCode.isNotEmpty()) {
            raw.firstOrNull { it.barcode.equals(cleanCode, ignoreCase = true) }?.let { return it }
        }

        if (cleanUnit.isNotEmpty()) {
            // Check explicit unitLabel or name match in JSON records (extra bulk tiers + variants)
            raw.firstOrNull { rec ->
                rec.unitLabel.equals(cleanUnit, ignoreCase = true) ||
                    rec.name.equals(cleanUnit, ignoreCase = true) ||
                    formatBulkTierUnitKey(rec, product.unitType).equals(cleanUnit, ignoreCase = true)
            }?.let { return it }
        }

        return null
    }

    /**
     * Produces a unique, human-readable unit identifier for a bulk tier (e.g., `"packet"` or
     * `"packet (0.5 kg)"` when multiple tiers share the same unit name like two packet sizes).
     */
    fun formatBulkTierUnitKey(tier: ProductVariantRecord, baseUnit: String): String {
        val unit = tier.unitLabel.trim().ifBlank { tier.name.trim() }
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val qtyStr = ProductFormValidator.formatCleanNumber(tier.effectivePackQty())
        return if (unit.isNotBlank() && qtyStr.isNotBlank()) {
            "$unit ($qtyStr $cleanBase)"
        } else {
            unit.ifBlank { cleanBase }
        }
    }

    /**
     * Resolves display label for a variant or bulk tier chip on Stock and POS cards.
     */
    fun formatChipLabel(record: ProductVariantRecord, baseUnit: String): String {
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val qty = record.effectivePackQty()
        val qtyStr = ProductFormValidator.formatCleanNumber(qty)
        val priceStr = ProductFormValidator.formatCleanNumber(record.unitPrice)
        return if (record.isBulkTier) {
            val unit = record.unitLabel.ifBlank { record.name }.ifBlank { "pack" }
            if (priceStr.isNotBlank()) "$unit ($qtyStr $cleanBase) • ₹$priceStr"
            else "$unit ($qtyStr $cleanBase)"
        } else {
            val label = record.name.ifBlank { record.unitLabel }.ifBlank { "Variant" }
            val qtySuffix = if (abs(qty - 1.0) > 1e-4) " ($qtyStr $cleanBase)" else ""
            if (priceStr.isNotBlank()) "$label$qtySuffix • ₹$priceStr" else "$label$qtySuffix"
        }
    }

    /**
     * Serializes barcode variants + primary bulk metadata (when barcode or MRP is set) +
     * extra bulk tiers into the single `barcodeVariantsJson` string.
     */
    fun serializeToJson(
        variants: List<ProductVariantRecord>,
        bulkTiers: List<ProductVariantRecord>,
        baseUnit: String = "piece",
        productCostPrice: Double = 0.0,
        secondaryTier: ProductVariantRecord? = null
    ): String {
        val maps = mutableListOf<Map<String, Any>>()

        // 1. Standard barcode variants
        for (v in variants) {
            val cleanName = v.name.trim()
            val cleanBarcode = v.barcode.trim()
            val cleanUnit = v.unitLabel.trim()
            if (cleanName.isBlank() && cleanBarcode.isBlank() && v.unitPrice <= 0.0) continue
            val qty = v.effectivePackQty()
            val entry = linkedMapOf<String, Any>(
                "barcode" to cleanBarcode,
                "name" to cleanName,
                "unitPrice" to v.unitPrice,
                "costPrice" to v.costPrice,
                "mrp" to v.mrp,
                "packQty" to qty,
                "tierType" to TIER_TYPE_VARIANT
            )
            if (cleanUnit.isNotBlank()) {
                entry["unitLabel"] = cleanUnit
            }
            maps.add(entry)
        }

        // 2. Bulk tiers: Tier #0 only persisted in JSON when it has barcode or mrp > 0;
        //    extra tiers (index >= 1) are always persisted in JSON.
        val validBulkTiers = bulkTiers.filter {
            it.unitLabel.isNotBlank() || it.name.isNotBlank() || it.packQty > 0.0 || it.unitPrice > 0.0 || it.barcode.isNotBlank() || it.mrp > 0.0
        }
        validBulkTiers.forEachIndexed { idx, tier ->
            val unit = tier.unitLabel.trim().ifBlank { tier.name.trim() }
            val qty = tier.effectivePackQty()
            val cleanBarcode = tier.barcode.trim()
            val shouldPersistInJson = idx > 0 || cleanBarcode.isNotEmpty() || tier.mrp > 0.0
            if (shouldPersistInJson && (unit.isNotBlank() || tier.unitPrice > 0.0 || cleanBarcode.isNotEmpty())) {
                val displayName = tier.name.trim().ifBlank {
                    val qtyStr = ProductFormValidator.formatCleanNumber(qty)
                    val cleanBase = baseUnit.trim().ifBlank { "piece" }
                    if (qtyStr.isNotBlank()) "$unit ($qtyStr $cleanBase)" else unit
                }
                val computedCost = if (tier.costPrice > 0.0) {
                    tier.costPrice
                } else if (productCostPrice > 0.0) {
                    PosCartLogic.roundClean(productCostPrice * qty, 4)
                } else {
                    0.0
                }
                val entry = linkedMapOf<String, Any>(
                    "barcode" to cleanBarcode,
                    "name" to displayName,
                    "unitPrice" to tier.unitPrice,
                    "costPrice" to computedCost,
                    "mrp" to tier.mrp,
                    "packQty" to qty,
                    "unitLabel" to unit,
                    "tierType" to TIER_TYPE_BULK,
                    "isPrimaryBulk" to (idx == 0)
                )
                maps.add(entry)
            }
        }

        // 3. Secondary Packaging tier (persisted only when a barcode is set)
        if (secondaryTier != null && secondaryTier.barcode.trim().isNotEmpty()) {
            val cleanBarcode = secondaryTier.barcode.trim()
            val secUnit = secondaryTier.unitLabel.trim().ifBlank { secondaryTier.name.trim() }
            val qty = secondaryTier.effectivePackQty()
            val displayName = secondaryTier.name.trim().ifBlank {
                val qtyStr = ProductFormValidator.formatCleanNumber(qty)
                val cleanBase = baseUnit.trim().ifBlank { "piece" }
                if (secUnit.isNotBlank() && qtyStr.isNotBlank()) "$secUnit ($qtyStr $cleanBase)"
                else secUnit.ifBlank { "Secondary Pack" }
            }
            val computedCost = if (secondaryTier.costPrice > 0.0) {
                secondaryTier.costPrice
            } else if (productCostPrice > 0.0) {
                PosCartLogic.roundClean(productCostPrice * qty, 4)
            } else {
                0.0
            }
            val entry = linkedMapOf<String, Any>(
                "barcode" to cleanBarcode,
                "name" to displayName,
                "unitPrice" to secondaryTier.unitPrice,
                "costPrice" to computedCost,
                "mrp" to secondaryTier.mrp,
                "packQty" to qty,
                "unitLabel" to secUnit,
                "tierType" to TIER_TYPE_SECONDARY,
                "isPrimaryBulk" to false
            )
            maps.add(entry)
        }

        if (maps.isEmpty()) return "[]"
        return try {
            listAdapter.toJson(maps)
        } catch (_: Exception) {
            "[]"
        }
    }

    /**
     * Losslessly serializes raw parsed variant, bulk, and secondary records back into `barcodeVariantsJson`,
     * preserving every field verbatim (used by idempotent repair passes and label updates).
     */
    fun serializeRawRecords(records: List<ProductVariantRecord>): String {
        if (records.isEmpty()) return "[]"
        val maps = records.map { rec ->
            val resolvedType = when {
                rec.isBulkTier -> TIER_TYPE_BULK
                rec.isSecondaryTier -> TIER_TYPE_SECONDARY
                else -> TIER_TYPE_VARIANT
            }
            val entry = linkedMapOf<String, Any>(
                "barcode" to rec.barcode.trim(),
                "name" to rec.name.trim(),
                "unitPrice" to rec.unitPrice,
                "costPrice" to rec.costPrice,
                "mrp" to rec.mrp,
                "packQty" to rec.effectivePackQty(),
                "tierType" to resolvedType
            )
            if (rec.unitLabel.isNotBlank()) {
                entry["unitLabel"] = rec.unitLabel.trim()
            }
            if (rec.isBulkTier) {
                entry["isPrimaryBulk"] = rec.isPrimaryBulk
            }
            entry
        }
        return try {
            listAdapter.toJson(maps)
        } catch (_: Exception) {
            "[]"
        }
    }

    /**
     * Checks whether a product has any variant or bulk tier barcodes or selectable variants.
     */
    fun hasAnyBarcodeVariants(product: Product): Boolean {
        return parseBarcodeVariants(product).isNotEmpty()
    }

    fun formatStockMultiplierLabel(packQty: Double, baseUnit: String, isBn: Boolean = false): String {
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val qtyStr = ProductFormValidator.formatCleanNumber(packQty).ifBlank { "1" }
        val baseDisplay = if (packQty == 1.0) cleanBase else ProductFormValidator.pluralizeUnit(cleanBase, packQty)
        return if (isBn) {
            "স্টক কমবে: $qtyStr $baseDisplay"
        } else {
            "Deducts $qtyStr $baseDisplay"
        }
    }

    fun formatRatePerBaseUnit(unitPrice: Double, packQty: Double, baseUnit: String): String? {
        if (unitPrice <= 0.0 || packQty <= 0.0) return null
        val rate = unitPrice / packQty
        if (!rate.isFinite()) return null
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        return "₹${String.format(Locale.US, "%.2f", rate)}/$cleanBase"
    }
}
