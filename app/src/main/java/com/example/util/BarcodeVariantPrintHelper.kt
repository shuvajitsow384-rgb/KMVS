package com.example.util

import com.example.data.model.Product
import com.example.ui.components.BarcodeVariant
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin state, unit-conversion, validation, auto-linking, and label-formatting helpers
 * shared by [com.example.ui.components.PrintLabelDialog] and unit tests.
 */
object BarcodeVariantPrintHelper {

    private val PACKET_LIKE_REGEX = Regex("""\b(packet|pack|pkt|pouch|sachet|bag)\b""", RegexOption.IGNORE_CASE)
    private val BOX_OR_BULK_NAME_REGEX = Regex("""\b(box|bulk|carton|case|বক্স|বাল্ক)\b""", RegexOption.IGNORE_CASE)
    private val LEGACY_BOX_QTY_REGEX = Regex("""^box\s*\(\s*([0-9]+(?:\.[0-9]+)?)\s+(.+?)\s*\)$""", RegexOption.IGNORE_CASE)
    private val PLAIN_QTY_UNIT_REGEX = Regex("""^([0-9]+(?:\.[0-9]+)?)\s+([a-zA-Z]+)$""")

    /**
     * Converts a user-entered pack display quantity and unit (e.g. `500` + `gram` on a `kg` product,
     * `1` + `dozen` on a `piece` product, or `1` + `packet` on a product with `secondaryUnitRatio = 8`)
     * into canonical base-unit stock deduction quantity.
     */
    fun computeBasePackQty(
        displayQty: Double,
        inputUnit: String,
        product: Product
    ): Double {
        if (!displayQty.isFinite() || displayQty <= 0.0) return 0.0
        val cleanInput = inputUnit.trim()
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        if (cleanInput.isEmpty() || cleanInput.equals(baseUnit, ignoreCase = true)) {
            return PosCartLogic.roundClean(displayQty, 6)
        }

        // 1. Standard weight/volume sub-unit conversion (gram <-> kg, ml <-> litre)
        if (VariantPackSizeHelper.isSubUnitConverted(cleanInput, baseUnit)) {
            return VariantPackSizeHelper.displayQtyToBasePackQty(displayQty, cleanInput, baseUnit)
        }

        val inputLower = cleanInput.lowercase(Locale.ROOT)
        val baseLower = baseUnit.lowercase(Locale.ROOT)

        // 2. Dozen -> pieces
        if (inputLower == "dozen" && baseLower in setOf("piece", "pieces", "pc", "pcs", "unit", "units")) {
            return PosCartLogic.roundClean(displayQty * 12.0, 6)
        }

        // 3. Configured secondary unit (e.g., packet = 8 piece)
        val secUnit = product.secondaryUnitType.trim()
        if (secUnit.isNotEmpty() &&
            cleanInput.equals(secUnit, ignoreCase = true) &&
            product.secondaryUnitRatio > 0.0
        ) {
            return PosCartLogic.roundClean(displayQty * product.secondaryUnitRatio, 6)
        }

        // 4. Configured primary bulk unit (e.g., box / carton = 24 piece)
        val bulkUnit = product.bulkUnitType.trim()
        if (bulkUnit.isNotEmpty() &&
            cleanInput.equals(bulkUnit, ignoreCase = true) &&
            product.bulkQuantity > 0.0
        ) {
            return PosCartLogic.roundClean(displayQty * product.bulkQuantity, 6)
        }

        // 5. Box pieces fallback
        if (inputLower == "box" && product.piecesPerBox > 0 && baseLower != "box") {
            return PosCartLogic.roundClean(displayQty * product.piecesPerBox.toDouble(), 6)
        }

        return PosCartLogic.roundClean(displayQty, 6)
    }

    /**
     * Best-effort recovery of missing `packQty` for legacy `PrintLabelDialog` variants saved before
     * `packQty` and `unitLabel` were persisted (e.g., `"Box (8 piece)"` or `"500 gram"`).
     */
    fun inferLegacyPackQtyFromName(
        rawName: String,
        product: Product
    ): Double? {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return null

        val boxMatch = LEGACY_BOX_QTY_REGEX.matchEntire(trimmed)
        if (boxMatch != null) {
            val q = boxMatch.groupValues[1].toDoubleOrNull()
            val u = boxMatch.groupValues[2].trim()
            if (q != null && q > 0.0) {
                val baseQty = computeBasePackQty(q, u, product)
                if (baseQty > 0.0 && abs(baseQty - 1.0) > 1e-4) {
                    return baseQty
                }
            }
        }

        val plainMatch = PLAIN_QTY_UNIT_REGEX.matchEntire(trimmed)
        if (plainMatch != null) {
            val q = plainMatch.groupValues[1].toDoubleOrNull()
            val u = plainMatch.groupValues[2].trim()
            if (q != null && q > 0.0) {
                val baseQty = computeBasePackQty(q, u, product)
                if (baseQty > 0.0 && abs(baseQty - 1.0) > 1e-4) {
                    return baseQty
                }
            }
        }

        return null
    }

    /**
     * Resolves the effective bulk/box quantity for [product], including `secondaryUnitRatio` when
     * `boxPrice` holds the multipack price and `bulkQuantity` / `piecesPerBox` are unset.
     */
    fun resolveEffectiveBulkQuantity(product: Product): Double {
        return when {
            product.bulkQuantity > 0.0 -> product.bulkQuantity
            product.piecesPerBox > 0 -> product.piecesPerBox.toDouble()
            product.secondaryUnitRatio > 0.0 -> product.secondaryUnitRatio
            else -> 1.0
        }
    }

    fun resolveEffectiveBulkUnit(product: Product): String {
        return product.bulkUnitType.trim().ifBlank {
            if (product.piecesPerBox > 0 || product.boxPrice > 0.0) "box"
            else product.unitType.trim().ifBlank { "box" }
        }
    }

    fun resolveEffectiveBulkPrice(product: Product): Double {
        return when {
            product.bulkPrice > 0.0 -> product.bulkPrice
            product.boxPrice > 0.0 -> product.boxPrice
            product.sellingPrice > 0.0 -> PosCartLogic.roundClean(product.sellingPrice * resolveEffectiveBulkQuantity(product), 2)
            else -> 0.0
        }
    }

    /**
     * True when [product] has explicit wholesale box/bulk pricing beyond a secondary packet price alias.
     */
    fun hasDistinctBulkConfig(product: Product): Boolean {
        val secUnit = product.secondaryUnitType.trim()
        val hasSecondaryNonBoxAlias = secUnit.isNotBlank() &&
            product.piecesPerBox <= 0 &&
            !secUnit.equals("box", ignoreCase = true)
        val hasDistinctBox = product.piecesPerBox > 0 || (product.boxPrice > 0.0 && !hasSecondaryNonBoxAlias)
        val hasBulk = product.bulkPrice > 0.0 || (product.bulkUnitType.trim().isNotBlank() && product.bulkQuantity > 0.0)
        return hasBulk || hasDistinctBox
    }

    fun shouldShowBoxBulkChip(product: Product, variants: List<BarcodeVariant>): Boolean {
        return hasDistinctBulkConfig(product) ||
            variants.any { it.tierType.equals(ProductVariantParser.TIER_TYPE_BULK, ignoreCase = true) }
    }

    fun isPacketLikeVariant(variant: BarcodeVariant): Boolean {
        if (variant.tierType.equals(ProductVariantParser.TIER_TYPE_SECONDARY, ignoreCase = true)) {
            return true
        }
        if (variant.tierType.equals(ProductVariantParser.TIER_TYPE_BULK, ignoreCase = true)) {
            return false
        }
        val combined = "${variant.unitLabel} ${variant.name}".trim()
        if (BOX_OR_BULK_NAME_REGEX.containsMatchIn(combined)) return false
        return PACKET_LIKE_REGEX.containsMatchIn(combined)
    }

    fun isSecondaryTier(variant: BarcodeVariant): Boolean =
        variant.tierType.equals(ProductVariantParser.TIER_TYPE_SECONDARY, ignoreCase = true)

    fun isBulkTier(variant: BarcodeVariant): Boolean =
        variant.tierType.equals(ProductVariantParser.TIER_TYPE_BULK, ignoreCase = true)

    fun isDedicatedChipVariant(variant: BarcodeVariant, hasBoxChip: Boolean, hasSecondaryChip: Boolean): Boolean {
        if (hasSecondaryChip && isSecondaryTier(variant)) return true
        if (hasBoxChip && isBulkTier(variant) && variant.isPrimaryBulk) return true
        return false
    }

    /**
     * Repairs legacy variants in memory (missing `packQty`, unscaled `costPrice`, or legacy
     * `"Box (...)"` entries saved as `VARIANT`) and deduplicates identical records.
     */
    fun repairAndDeduplicateVariants(
        product: Product,
        variants: List<BarcodeVariant>
    ): List<BarcodeVariant> {
        if (variants.isEmpty()) return emptyList()
        val seenKeys = HashSet<String>(variants.size)
        val result = ArrayList<BarcodeVariant>(variants.size)

        for (raw in variants) {
            val cleanBarcode = raw.barcode.trim()
            val cleanUnitLabel = raw.unitLabel.trim()
            val basePackQty = when {
                raw.packQty > 0.0 && abs(raw.packQty - 1.0) > 1e-4 -> raw.packQty
                isSecondaryTier(raw) && product.secondaryUnitRatio > 0.0 -> product.secondaryUnitRatio
                isBulkTier(raw) && raw.isPrimaryBulk -> resolveEffectiveBulkQuantity(product)
                cleanUnitLabel.isBlank() && !isSecondaryTier(raw) -> {
                    inferLegacyPackQtyFromName(raw.name, product) ?: 1.0
                }
                else -> 1.0
            }.let { if (it.isFinite() && it > 0.0) it else 1.0 }

            val looksLikeLegacyBox = !isBulkTier(raw) &&
                !isSecondaryTier(raw) &&
                cleanUnitLabel.isBlank() &&
                LEGACY_BOX_QTY_REGEX.matches(raw.name.trim())

            val resolvedTierType = when {
                isSecondaryTier(raw) -> ProductVariantParser.TIER_TYPE_SECONDARY
                isBulkTier(raw) || looksLikeLegacyBox -> ProductVariantParser.TIER_TYPE_BULK
                else -> ProductVariantParser.TIER_TYPE_VARIANT
            }
            val resolvedIsPrimaryBulk = when {
                resolvedTierType != ProductVariantParser.TIER_TYPE_BULK -> false
                raw.isPrimaryBulk -> true
                looksLikeLegacyBox -> result.none { it.tierType == ProductVariantParser.TIER_TYPE_BULK && it.isPrimaryBulk }
                else -> result.none { it.tierType == ProductVariantParser.TIER_TYPE_BULK && it.isPrimaryBulk }
            }
            val resolvedUnitLabel = when {
                cleanUnitLabel.isNotBlank() -> cleanUnitLabel
                resolvedTierType == ProductVariantParser.TIER_TYPE_SECONDARY ->
                    product.secondaryUnitType.trim().ifBlank { "packet" }
                resolvedTierType == ProductVariantParser.TIER_TYPE_BULK ->
                    resolveEffectiveBulkUnit(product)
                else -> ""
            }
            val resolvedPrice = if (raw.unitPrice > 0.0) raw.unitPrice else product.sellingPrice
            val isUnscaled = VariantPackSizeHelper.isLikelyUnscaledCost(
                enteredCost = raw.costPrice,
                enteredSell = resolvedPrice,
                basePackQty = basePackQty,
                baseCostPrice = product.costPrice,
                baseSellingPrice = product.sellingPrice
            )
            val resolvedCost = when {
                !isUnscaled && raw.costPrice > 0.0 -> raw.costPrice
                product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * basePackQty, 4)
                else -> 0.0
            }

            val dedupKey = if (cleanBarcode.isNotEmpty()) {
                "${resolvedTierType.lowercase(Locale.ROOT)}::${cleanBarcode.lowercase(Locale.ROOT)}"
            } else {
                "${resolvedTierType.lowercase(Locale.ROOT)}::${raw.name.trim().lowercase(Locale.ROOT)}::$basePackQty"
            }
            if (!seenKeys.add(dedupKey)) continue

            result.add(
                raw.copy(
                    barcode = cleanBarcode,
                    unitPrice = resolvedPrice,
                    costPrice = resolvedCost,
                    packQty = basePackQty,
                    unitLabel = resolvedUnitLabel,
                    tierType = resolvedTierType,
                    isPrimaryBulk = resolvedIsPrimaryBulk
                )
            )
        }
        return result
    }

    /**
     * Generates a valid EAN-13 barcode guaranteed not to collide with [product.barcode],
     * any record in [currentVariants], any code in [extraExcluded], or any product in [existingProducts].
     */
    fun generateDistinctBarcode(
        product: Product,
        currentVariants: List<BarcodeVariant>,
        existingProducts: List<Product>,
        extraExcluded: Set<String> = emptySet()
    ): String {
        val excluded = HashSet<String>(currentVariants.size + extraExcluded.size + 2)
        product.barcode.trim().takeIf { it.isNotEmpty() }?.let { excluded.add(it) }
        for (v in currentVariants) {
            v.barcode.trim().takeIf { it.isNotEmpty() }?.let { excluded.add(it) }
        }
        for (ex in extraExcluded) {
            ex.trim().takeIf { it.isNotEmpty() }?.let { excluded.add(it) }
        }
        return ProductFormValidator.generateUniqueBarcode(
            existingProducts = existingProducts,
            extraExcluded = excluded
        )
    }

    /**
     * Checks whether [candidateBarcode] conflicts with the product's primary barcode,
     * any other variant/tier in [currentVariants] (excluding [excludeVariantIndex]),
     * or any other product in [existingProducts].
     */
    fun findBarcodeConflict(
        candidateBarcode: String,
        product: Product,
        currentVariants: List<BarcodeVariant>,
        existingProducts: List<Product>,
        excludeVariantIndex: Int = -1,
        isBn: Boolean = false
    ): String? {
        val clean = candidateBarcode.trim()
        if (clean.isEmpty()) {
            return if (isBn) "বারকোড লিখুন বা তৈরি করুন" else "Barcode is required"
        }
        if (product.barcode.trim().equals(clean, ignoreCase = true)) {
            return if (isBn) {
                "এই বারকোডটি খুচরা পণ্যের মূল বারকোডের সাথে মিলে গেছে"
            } else {
                "Matches the Single Piece retail barcode (${product.barcode.trim()})"
            }
        }
        currentVariants.forEachIndexed { idx, variant ->
            if (idx != excludeVariantIndex && variant.barcode.trim().equals(clean, ignoreCase = true)) {
                val otherName = variant.name.ifBlank { variant.unitLabel }.ifBlank { "Variant #${idx + 1}" }
                return if (isBn) {
                    "এই বারকোডটি '$otherName'-এ ব্যবহৃত হচ্ছে"
                } else {
                    "Already used by variant '$otherName'"
                }
            }
        }
        for (other in existingProducts) {
            if (other.id == product.id) continue
            val displayName = other.nameEn.ifBlank { other.nameBn }.ifBlank { "Another product" }
            if (other.barcode.trim().equals(clean, ignoreCase = true)) {
                return if (isBn) {
                    "এই বারকোডটি '$displayName'-এ ব্যবহৃত হচ্ছে"
                } else {
                    "Already used by '$displayName'"
                }
            }
            val otherVariants = ProductFormValidator.extractVariantBarcodes(other.barcodeVariantsJson)
            if (otherVariants.any { it.equals(clean, ignoreCase = true) }) {
                return if (isBn) {
                    "'$displayName (ভ্যারিয়েন্ট)'-এর সাথে বারকোড মিলে গেছে"
                } else {
                    "Already used by '$displayName (Variant)'"
                }
            }
        }
        return null
    }

    /**
     * Ensures a `TIER_TYPE_BULK` Box/Bulk variant exists and stays synced with [packetVariant]
     * whenever the user taps or creates a packet barcode variant. Idempotent: never duplicates
     * existing primary bulk or matching-qty Box/Bulk records and preserves already-assigned barcodes.
     */
    fun ensureLinkedBoxBulkForPacket(
        product: Product,
        currentVariants: List<BarcodeVariant>,
        packetVariant: BarcodeVariant,
        existingProducts: List<Product>,
        barcodeGenerator: (() -> String)? = null
    ): Pair<List<BarcodeVariant>, BarcodeVariant> {
        val repaired = repairAndDeduplicateVariants(product, currentVariants).toMutableList()
        val targetQty = when {
            packetVariant.packQty > 0.0 -> packetVariant.packQty
            else -> resolveEffectiveBulkQuantity(product)
        }
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val qtyStr = ProductFormValidator.formatCleanNumber(targetQty).ifBlank { "1" }
        val boxUnit = product.bulkUnitType.trim().ifBlank { "box" }
        val boxName = "Box ($qtyStr $baseUnit)"

        val existingBulkIdx = repaired.indexOfFirst { v ->
            isBulkTier(v) && (v.isPrimaryBulk || abs(v.packQty - targetQty) < 1e-4)
        }
        if (existingBulkIdx >= 0) {
            val existing = repaired[existingBulkIdx]
            val keptBarcode = existing.barcode.trim().ifBlank {
                barcodeGenerator?.invoke() ?: generateDistinctBarcode(product, repaired, existingProducts)
            }
            val resolvedPrice = when {
                existing.unitPrice > 0.0 -> existing.unitPrice
                product.bulkPrice > 0.0 -> product.bulkPrice
                packetVariant.unitPrice > 0.0 -> packetVariant.unitPrice
                else -> product.sellingPrice * targetQty
            }
            val resolvedMrp = when {
                existing.mrp > 0.0 -> existing.mrp
                packetVariant.mrp > 0.0 -> packetVariant.mrp
                product.boxMrp > 0.0 -> product.boxMrp
                product.mrp > 0.0 -> PosCartLogic.roundClean(product.mrp * targetQty, 2)
                else -> resolvedPrice
            }
            val resolvedCost = when {
                product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * targetQty, 4)
                existing.costPrice > 0.0 -> existing.costPrice
                else -> packetVariant.costPrice
            }
            val updatedBox = existing.copy(
                barcode = keptBarcode,
                name = existing.name.ifBlank { boxName },
                unitPrice = resolvedPrice,
                costPrice = resolvedCost,
                mrp = resolvedMrp,
                packQty = targetQty,
                unitLabel = existing.unitLabel.ifBlank { boxUnit },
                tierType = ProductVariantParser.TIER_TYPE_BULK,
                isPrimaryBulk = true
            )
            repaired[existingBulkIdx] = updatedBox
            return repaired to updatedBox
        }

        val freshBoxCode = barcodeGenerator?.invoke()
            ?: generateDistinctBarcode(product, repaired, existingProducts)
        val resolvedPrice = when {
            product.bulkPrice > 0.0 -> product.bulkPrice
            packetVariant.unitPrice > 0.0 -> packetVariant.unitPrice
            else -> PosCartLogic.roundClean(product.sellingPrice * targetQty, 2)
        }
        val resolvedMrp = when {
            product.boxMrp > 0.0 -> product.boxMrp
            packetVariant.mrp > 0.0 -> packetVariant.mrp
            product.mrp > 0.0 -> PosCartLogic.roundClean(product.mrp * targetQty, 2)
            else -> resolvedPrice
        }
        val resolvedCost = when {
            product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * targetQty, 4)
            packetVariant.costPrice > 0.0 -> packetVariant.costPrice
            else -> 0.0
        }
        val newBox = BarcodeVariant(
            barcode = freshBoxCode,
            name = boxName,
            unitPrice = resolvedPrice,
            costPrice = resolvedCost,
            mrp = resolvedMrp,
            packQty = targetQty,
            unitLabel = boxUnit,
            tierType = ProductVariantParser.TIER_TYPE_BULK,
            isPrimaryBulk = repaired.none { isBulkTier(it) && it.isPrimaryBulk }
        )
        repaired.add(newBox)
        return repaired to newBox
    }

    /**
     * Resolves or creates the single `TIER_TYPE_BULK` record when the user taps `Box/Bulk`.
     */
    fun selectOrCreateBoxBulkVariant(
        product: Product,
        currentVariants: List<BarcodeVariant>,
        existingProducts: List<Product>,
        barcodeGenerator: (() -> String)? = null
    ): Pair<List<BarcodeVariant>, BarcodeVariant> {
        val repaired = repairAndDeduplicateVariants(product, currentVariants).toMutableList()
        val bulkQty = resolveEffectiveBulkQuantity(product)
        val bulkUnit = resolveEffectiveBulkUnit(product)
        val bulkPrice = resolveEffectiveBulkPrice(product)
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val qtyStr = ProductFormValidator.formatCleanNumber(bulkQty).ifBlank { "1" }
        val boxName = "Box ($qtyStr $baseUnit)"

        val existingIdx = repaired.indexOfFirst { v ->
            isBulkTier(v) && (v.isPrimaryBulk || abs(v.packQty - bulkQty) < 1e-4)
        }
        if (existingIdx >= 0) {
            val existing = repaired[existingIdx]
            val keptBarcode = existing.barcode.trim().ifBlank {
                barcodeGenerator?.invoke() ?: generateDistinctBarcode(product, repaired, existingProducts)
            }
            val resolvedPrice = if (existing.unitPrice > 0.0) existing.unitPrice else bulkPrice
            val resolvedMrp = when {
                existing.mrp > 0.0 -> existing.mrp
                product.boxMrp > 0.0 -> product.boxMrp
                else -> resolvedPrice
            }
            val resolvedCost = when {
                product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * bulkQty, 4)
                existing.costPrice > 0.0 -> existing.costPrice
                else -> 0.0
            }
            val upgraded = existing.copy(
                barcode = keptBarcode,
                name = if (existing.name.isBlank() || LEGACY_BOX_QTY_REGEX.matches(existing.name.trim())) boxName else existing.name,
                unitPrice = resolvedPrice,
                costPrice = resolvedCost,
                mrp = resolvedMrp,
                packQty = bulkQty,
                unitLabel = existing.unitLabel.ifBlank { bulkUnit },
                tierType = ProductVariantParser.TIER_TYPE_BULK,
                isPrimaryBulk = true
            )
            repaired[existingIdx] = upgraded
            return repaired to upgraded
        }

        val freshCode = barcodeGenerator?.invoke()
            ?: generateDistinctBarcode(product, repaired, existingProducts)
        val resolvedMrp = when {
            product.boxMrp > 0.0 -> product.boxMrp
            product.mrp > 0.0 -> PosCartLogic.roundClean(product.mrp * bulkQty, 2)
            else -> bulkPrice
        }
        val created = BarcodeVariant(
            barcode = freshCode,
            name = boxName,
            unitPrice = bulkPrice,
            costPrice = PosCartLogic.roundClean(product.costPrice * bulkQty, 4),
            mrp = resolvedMrp,
            packQty = bulkQty,
            unitLabel = bulkUnit,
            tierType = ProductVariantParser.TIER_TYPE_BULK,
            isPrimaryBulk = true
        )
        repaired.add(created)
        return repaired to created
    }

    /**
     * Formats accurate sticker `Qty :` text for a variant, preserving base-unit deduction quantity
     * (e.g., `"8 piece"`, `"500 gm"`, `"1.5 kg"`).
     */
    fun formatStickerQuantity(variant: BarcodeVariant, baseUnit: String): String {
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val qty = if (variant.packQty.isFinite() && variant.packQty > 0.0) variant.packQty else 1.0
        val cleanUnitLabel = variant.unitLabel.trim()
        if (cleanUnitLabel.isNotEmpty() && VariantPackSizeHelper.isSubUnitConverted(cleanUnitLabel, cleanBase)) {
            val dispStr = VariantPackSizeHelper.formatDisplayQtyForUnit(qty, cleanUnitLabel, cleanBase).ifBlank { "1" }
            return "$dispStr $cleanUnitLabel"
        }
        val qtyStr = ProductFormValidator.formatCleanNumber(qty).ifBlank { "1" }
        return "$qtyStr $cleanBase"
    }

    /**
     * Resolves sticker header tag (`BULK BOX`, secondary unit like `PACKET`, or `VARIANT`).
     */
    fun resolveStickerTag(variant: BarcodeVariant, product: Product): String {
        return when {
            isBulkTier(variant) -> "BULK BOX"
            isSecondaryTier(variant) ->
                variant.unitLabel.trim()
                    .ifBlank { product.secondaryUnitType.trim() }
                    .ifBlank { "PACK" }
                    .uppercase(Locale.US)
            else -> "VARIANT"
        }
    }

    /**
     * Deduplicates variants for Bulk Print All Variants (filters blank barcodes & keeps unique barcodes).
     */
    fun collectPrintableVariants(variants: List<BarcodeVariant>): List<BarcodeVariant> {
        val seen = HashSet<String>(variants.size)
        return variants.filter { v ->
            val code = v.barcode.trim()
            code.isNotEmpty() && seen.add(code.lowercase(Locale.ROOT))
        }
    }
}
