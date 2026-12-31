package com.example.util

import androidx.compose.runtime.Immutable
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.ui.components.BarcodeVariant
import java.util.Locale
import kotlin.math.abs

@Immutable
data class PosCardChipUiModel(
    val label: String,
    val isBulk: Boolean,
    val sourceIndex: Int
)

@Immutable
data class PosProductUiModel(
    val product: Product,
    val primaryName: String,
    val secondaryName: String,
    val sectionLetter: String,
    val variants: List<BarcodeVariant>,
    val visibleBulkTiers: List<ProductVariantRecord>,
    val preformattedChips: List<PosCardChipUiModel>,
    val expiryBadge: ParsedExpiry?,
    val expiryChipLabelEn: String?,
    val expiryChipLabelBn: String?,
    val formattedRetailPrice: String,
    val formattedSecondaryLine: String?,
    val formattedBoxLine: String?,
    val formattedWholesaleLine: String?,
    val formattedStock: String,
    val isOutOfStock: Boolean,
    val isLowStock: Boolean,
    val sourceBatches: List<ProductBatch> = emptyList(),
    val compactRetailPriceText: String = "₹${PosCartLogic.formatCleanNumber(product.sellingPrice)} / ${product.unitType}",
    val compactMetaLine: String? = null,
    val initialAvatarChar: String = "#",
    val stockBadgeCountText: String = PosCartLogic.formatCleanNumber(product.currentStock.coerceAtLeast(0.0))
)

@Immutable
data class PosCatalogSectionAnchor(
    val letter: String,
    val firstProductIndex: Int
)

/**
 * Off-main-thread pre-computation and indexing for the POS product grid.
 * Eliminates per-card Moshi JSON parsing, SimpleDateFormat expiry parsing, chip label
 * formatting, and price string formatting during LazyVerticalGrid scroll frames.
 */
object PosCatalogIndexHelper {

    private const val THIRTY_DAYS_MILLIS = 30L * 24L * 60L * 60L * 1000L

    fun buildUiModel(
        product: Product,
        productBatches: List<ProductBatch>,
        expiryThresholdDays: Int = 7
    ): PosProductUiModel {
        val primaryName = product.nameBn.ifBlank { product.nameEn }.trim()
        val secondaryName = if (product.nameBn.isNotBlank()) product.nameEn.trim() else ""

        val parsedRaw = ProductVariantParser.parseRawJson(product.barcodeVariantsJson)
        val variants = parsedRaw
            .asSequence()
            .filter { !it.isBulkTier && !it.isSecondaryTier }
            .map { rec ->
                val resolvedQty = ProductVariantParser.resolveEffectivePackQty(product, rec)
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
                BarcodeVariant(
                    barcode = rec.barcode,
                    name = rec.name,
                    unitPrice = resolvedPrice,
                    costPrice = resolvedCost,
                    mrp = resolvedMrp,
                    packQty = resolvedQty,
                    unitLabel = rec.unitLabel,
                    tierType = rec.tierType,
                    isPrimaryBulk = rec.isPrimaryBulk
                )
            }
            .toList()

        val bulkTiers = ProductVariantParser.parseBulkTiers(product)
        val secType = product.secondaryUnitType.trim()
        val bulkType = product.bulkUnitType.trim()
        val visibleBulkTiers = bulkTiers.filter { tier ->
            tier.packQty > 0.0 && tier.unitPrice > 0.0 &&
                !(secType.isNotBlank() &&
                    tier.unitLabel.equals(secType, ignoreCase = true) &&
                    abs(tier.packQty - product.secondaryUnitRatio) < 1e-4)
        }

        val preformattedChips = ArrayList<PosCardChipUiModel>(visibleBulkTiers.size + variants.size)
        visibleBulkTiers.forEachIndexed { idx, tier ->
            preformattedChips.add(
                PosCardChipUiModel(
                    label = ProductVariantParser.formatChipLabel(tier, product.unitType),
                    isBulk = true,
                    sourceIndex = idx
                )
            )
        }
        variants.forEachIndexed { idx, variant ->
            val variantRec = ProductVariantRecord(
                barcode = variant.barcode,
                name = variant.name,
                unitPrice = variant.unitPrice,
                costPrice = variant.costPrice,
                mrp = variant.mrp,
                packQty = variant.packQty,
                unitLabel = variant.unitLabel,
                tierType = ProductVariantParser.TIER_TYPE_VARIANT
            )
            preformattedChips.add(
                PosCardChipUiModel(
                    label = ProductVariantParser.formatChipLabel(variantRec, product.unitType),
                    isBulk = false,
                    sourceIndex = idx
                )
            )
        }

        val expiryBadge = ExpiryUtils.getProductExpiryBadge(
            product = product,
            productBatches = productBatches,
            thresholdDays = expiryThresholdDays,
            onlyInStock = true
        )
        val showExpiry = expiryBadge != null &&
            (expiryBadge.urgency == ExpiryUrgency.EXPIRED ||
                expiryBadge.urgency == ExpiryUrgency.EXPIRING_SOON)
        val expiryChipLabelEn = if (showExpiry && expiryBadge != null) {
            when {
                expiryBadge.urgency == ExpiryUrgency.EXPIRED -> "EXPIRED"
                expiryBadge.daysRemaining == 0 -> "Exp Today"
                else -> "Exp ${expiryBadge.daysRemaining}d"
            }
        } else null
        val expiryChipLabelBn = if (showExpiry && expiryBadge != null) {
            when {
                expiryBadge.urgency == ExpiryUrgency.EXPIRED -> "মেয়াদোত্তীর্ণ"
                expiryBadge.daysRemaining == 0 -> "আজ শেষ"
                else -> "${expiryBadge.daysRemaining}দিন"
            }
        } else null

        val formattedRetailPrice = "₹${String.format(Locale.US, "%.2f", product.sellingPrice)} / ${product.unitType}"
        val compactRetailPriceText = "₹${PosCartLogic.formatCleanNumber(product.sellingPrice)} / ${product.unitType.ifBlank { "piece" }}"

        val formattedSecondaryLine = if (secType.isNotBlank() && product.secondaryUnitRatio > 1.0) {
            val secPrice = if (product.boxPrice > 0.0) product.boxPrice else (product.sellingPrice * product.secondaryUnitRatio)
            "$secType: ₹${PosCartLogic.formatCleanNumber(secPrice)} (${PosCartLogic.formatCleanNumber(product.secondaryUnitRatio)} ${product.unitType}s)"
        } else {
            null
        }

        val formattedBoxLine = if (
            product.piecesPerBox > 0 &&
            product.boxPrice > 0.0 &&
            !secType.equals("box", ignoreCase = true) &&
            !bulkType.equals("box", ignoreCase = true)
        ) {
            "box: ₹${PosCartLogic.formatCleanNumber(product.boxPrice)} (${product.piecesPerBox} pcs)"
        } else {
            null
        }

        val formattedWholesaleLine = if (product.wholesalePrice > 0.0) {
            "WS: ₹${PosCartLogic.formatCleanNumber(product.wholesalePrice)}"
        } else {
            null
        }

        val compactPackPart = when {
            formattedSecondaryLine != null -> formattedSecondaryLine
            formattedBoxLine != null -> formattedBoxLine
            else -> null
        }
        val compactMetaLine = listOfNotNull(formattedWholesaleLine, compactPackPart)
            .joinToString(" • ")
            .ifBlank { null }

        val isOutOfStock = product.currentStock <= 0.0
        val isLowStock = !isOutOfStock && LowStockAlertPolicy.isActiveLowStockAlert(product)
        val stockFormatted = PosCartLogic.formatCleanNumber(product.currentStock)
        val stockUnit = if (product.unitType.equals("piece", ignoreCase = true)) {
            if (isOutOfStock) "pcs" else "pieces"
        } else {
            product.unitType
        }
        val formattedStock = when {
            isOutOfStock -> "Stock: 0 ${if (product.unitType.equals("piece", ignoreCase = true)) "pcs" else product.unitType}"
            product.secondaryUnitRatio > 1.0 -> {
                val packets = (product.currentStock / product.secondaryUnitRatio).toInt()
                "Stock: $stockFormatted $stockUnit (≈ $packets ${product.secondaryUnitType})"
            }
            else -> "Stock: $stockFormatted $stockUnit"
        }
        val stockBadgeCountText = PosCartLogic.formatCleanNumber(product.currentStock.coerceAtLeast(0.0))
        val initialAvatarChar = primaryName.firstOrNull { !it.isWhitespace() }?.uppercaseChar()?.toString() ?: "#"

        return PosProductUiModel(
            product = product,
            primaryName = primaryName,
            secondaryName = secondaryName,
            sectionLetter = resolveSectionLetter(primaryName),
            variants = variants,
            visibleBulkTiers = visibleBulkTiers,
            preformattedChips = preformattedChips,
            expiryBadge = expiryBadge,
            expiryChipLabelEn = expiryChipLabelEn,
            expiryChipLabelBn = expiryChipLabelBn,
            formattedRetailPrice = formattedRetailPrice,
            formattedSecondaryLine = formattedSecondaryLine,
            formattedBoxLine = formattedBoxLine,
            formattedWholesaleLine = formattedWholesaleLine,
            formattedStock = formattedStock,
            isOutOfStock = isOutOfStock,
            isLowStock = isLowStock,
            sourceBatches = productBatches,
            compactRetailPriceText = compactRetailPriceText,
            compactMetaLine = compactMetaLine,
            initialAvatarChar = initialAvatarChar,
            stockBadgeCountText = stockBadgeCountText
        )
    }

    /**
     * Computes quantity sold per product ID across valid, non-deleted, non-held sales in the last 30 days.
     */
    fun computeLast30DaysSoldQtyMap(
        sales: List<com.example.data.model.Sale>,
        allSaleItems: List<com.example.data.model.SaleItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): Map<String, Double> {
        if (sales.isEmpty() || allSaleItems.isEmpty()) return emptyMap()
        val cutoffMillis = nowMillis - THIRTY_DAYS_MILLIS
        val validSaleIds = HashSet<String>(sales.size)
        for (sale in sales) {
            if (!sale.isDeleted &&
                !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true) &&
                sale.datetime >= cutoffMillis
            ) {
                validSaleIds.add(sale.id)
            }
        }
        if (validSaleIds.isEmpty()) return emptyMap()
        val qtyMap = HashMap<String, Double>()
        for (item in allSaleItems) {
            if (item.saleId in validSaleIds && item.productId.isNotBlank() && item.quantity > 0.0) {
                qtyMap[item.productId] = (qtyMap[item.productId] ?: 0.0) + item.quantity
            }
        }
        return qtyMap
    }

    /**
     * Resolves the Quick-Add strip items: manually pinned items stay first, followed by
     * the top sold items of the last 30 days up to [maxItems] (10 by default).
     */
    fun resolveQuickAddProducts(
        products: List<Product>,
        pinnedQuickProductIds: List<String>,
        soldQtyLast30Days: Map<String, Double>,
        maxItems: Int = 10
    ): List<Product> {
        val activeProducts = products.filter { !it.isDeleted }
        if (activeProducts.isEmpty() || maxItems <= 0) return emptyList()
        val activeMap = activeProducts.associateBy { it.id }

        val pinned = pinnedQuickProductIds.mapNotNull { activeMap[it] }.take(maxItems)
        val usedIds = HashSet<String>(pinned.size).apply {
            pinned.forEach { add(it.id) }
        }
        val remaining = (maxItems - pinned.size).coerceAtLeast(0)
        val topSold30d = if (remaining > 0 && soldQtyLast30Days.isNotEmpty()) {
            soldQtyLast30Days.entries
                .asSequence()
                .filter { it.value > 0.0 && it.key !in usedIds }
                .sortedByDescending { it.value }
                .mapNotNull { activeMap[it.key] }
                .take(remaining)
                .toList()
        } else {
            emptyList()
        }
        val combined = pinned + topSold30d
        if (combined.size < 6) {
            combined.forEach { usedIds.add(it.id) }
            return combined + activeProducts
                .filter { it.id !in usedIds && it.currentStock > 0.0 }
                .take(6 - combined.size)
        }
        return combined
    }

    /**
     * Incrementally rebuilds the product UI model map on a background thread,
     * reusing existing models whenever a product and its batches are unchanged.
     */
    fun buildIncrementalModelMap(
        products: List<Product>,
        batchesByProduct: Map<String, List<ProductBatch>>,
        previousMap: Map<String, PosProductUiModel>,
        expiryThresholdDays: Int = 7
    ): Map<String, PosProductUiModel> {
        val result = LinkedHashMap<String, PosProductUiModel>(products.size)
        for (product in products) {
            val batches = batchesByProduct[product.id].orEmpty()
            val cached = previousMap[product.id]
            if (cached != null && cached.product == product && cached.sourceBatches == batches) {
                result[product.id] = cached
            } else {
                result[product.id] = buildUiModel(product, batches, expiryThresholdDays)
            }
        }
        return result
    }

    fun resolveSectionLetter(name: String): String {
        val trimmed = name.trim()
        for (ch in trimmed) {
            if (ch in 'a'..'z' || ch in 'A'..'Z') {
                return ch.uppercaseChar().toString()
            }
            // Bengali letter range (অ..হ, vowels/consonants, excluding combining signs/punctuation)
            if (ch in '\u0985'..'\u09B9' || ch in '\u09DC'..'\u09DF') {
                return ch.toString()
            }
            if (ch in '0'..'9' || ch in '\u09E6'..'\u09EF') {
                return "#"
            }
        }
        return "#"
    }

    fun buildLetterAnchors(models: List<PosProductUiModel>): List<PosCatalogSectionAnchor> {
        if (models.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val anchors = ArrayList<PosCatalogSectionAnchor>()
        for (i in models.indices) {
            val letter = models[i].sectionLetter
            if (seen.add(letter)) {
                anchors.add(PosCatalogSectionAnchor(letter = letter, firstProductIndex = i))
            }
        }
        return anchors
    }

    fun sampleRailAnchors(
        anchors: List<PosCatalogSectionAnchor>,
        maxLabels: Int = 14
    ): List<PosCatalogSectionAnchor> {
        if (anchors.size <= maxLabels || maxLabels <= 2) return anchors
        val result = ArrayList<PosCatalogSectionAnchor>(maxLabels)
        val lastIdx = anchors.lastIndex
        val step = lastIdx.toDouble() / (maxLabels - 1).toDouble()
        var lastAdded = -1
        for (slot in 0 until maxLabels) {
            val idx = if (slot == maxLabels - 1) lastIdx else kotlin.math.round(slot * step).toInt().coerceIn(0, lastIdx)
            if (idx != lastAdded) {
                result.add(anchors[idx])
                lastAdded = idx
            }
        }
        return result
    }
}
