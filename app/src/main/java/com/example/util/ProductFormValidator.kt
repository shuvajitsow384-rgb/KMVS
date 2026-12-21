package com.example.util

import com.example.data.model.Product
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

data class PricingMetrics(
    val profitAmount: Double,
    val marginPercent: Double,
    val markupPercent: Double,
    val discountFromMrpPercent: Double,
    val hasCost: Boolean,
    val hasMrp: Boolean,
    val isSellingBelowCost: Boolean,
    val isSellingAboveMrp: Boolean,
    val customerSavingsAmount: Double = 0.0
)

data class TierProfitMetrics(
    val perUnitRate: Double,
    val totalCostAmount: Double?,
    val packProfitAmount: Double?,
    val perUnitProfitAmount: Double?,
    val marginPercent: Double?,
    val discountVsRetailPercent: Double?,
    val isHigherThanRetail: Boolean,
    val isSellingBelowCost: Boolean
)

data class TierRates(
    val boxPerPieceRate: Double?,
    val boxDiscountVsRetailPercent: Double?,
    val bulkPerUnitRate: Double?,
    val bulkDiscountVsRetailPercent: Double?,
    val wholesaleDiscountVsRetailPercent: Double?,
    val wholesaleProfitPerUnit: Double?,
    val secondaryPerUnitRate: Double? = null,
    val secondaryDiscountVsRetailPercent: Double? = null,
    val isSecondaryPackRateHigherThanRetail: Boolean = false,
    val isBoxRateHigherThanRetail: Boolean = false,
    val isBulkRateHigherThanRetail: Boolean = false,
    val secondaryPackProfit: Double? = null,
    val secondaryPerUnitProfit: Double? = null,
    val secondaryMarginPercent: Double? = null,
    val isSecondaryBelowCost: Boolean = false,
    val wholesaleMarginPercent: Double? = null,
    val isWholesaleBelowCost: Boolean = false,
    val boxPackProfit: Double? = null,
    val boxPerPieceProfit: Double? = null,
    val boxMarginPercent: Double? = null,
    val isBoxBelowCost: Boolean = false,
    val bulkPackProfit: Double? = null,
    val bulkPerUnitProfit: Double? = null,
    val bulkMarginPercent: Double? = null,
    val isBulkBelowCost: Boolean = false
)

data class ExpiryCountdownDisplay(
    val text: String,
    val urgency: ExpiryUrgency
)

enum class ProductFormErrorField {
    NAME_EN,
    SELLING_PRICE,
    MRP,
    COST_PRICE,
    STOCK,
    LOW_STOCK,
    BARCODE,
    EXPIRY,
    MORE_SECONDARY,
    MORE_WHOLESALE,
    MORE_BOX,
    MORE_BULK,
    MORE_ONLINE,
    MORE_VARIANTS
}

data class QuickAddFieldErrors(
    val nameEnError: String? = null,
    val sellingPriceError: String? = null,
    val mrpError: String? = null,
    val costPriceError: String? = null,
    val currentStockError: String? = null,
    val lowStockError: String? = null,
    val barcodeError: String? = null,
    val expiryDateError: String? = null
) {
    val hasAnyError: Boolean
        get() = firstErrorField != null

    val firstErrorField: ProductFormErrorField?
        get() = when {
            nameEnError != null -> ProductFormErrorField.NAME_EN
            sellingPriceError != null -> ProductFormErrorField.SELLING_PRICE
            mrpError != null -> ProductFormErrorField.MRP
            costPriceError != null -> ProductFormErrorField.COST_PRICE
            currentStockError != null -> ProductFormErrorField.STOCK
            lowStockError != null -> ProductFormErrorField.LOW_STOCK
            barcodeError != null -> ProductFormErrorField.BARCODE
            expiryDateError != null -> ProductFormErrorField.EXPIRY
            else -> null
        }

    val firstErrorMessage: String?
        get() = nameEnError
            ?: sellingPriceError
            ?: mrpError
            ?: costPriceError
            ?: currentStockError
            ?: lowStockError
            ?: barcodeError
            ?: expiryDateError
}

data class ClampedMaxOrderResult(
    val clampedText: String,
    val clampedValue: Double,
    val wasClamped: Boolean
)

data class SyncedMaxOrderResult(
    val maxOrderText: String,
    val isAutoSynced: Boolean,
    val wasClamped: Boolean
)

data class MoreDetailsFieldErrors(
    val secondaryUnitError: String? = null,
    val secondaryRatioError: String? = null,
    val secondaryPackPriceError: String? = null,
    val secondaryBarcodeError: String? = null,
    val wholesaleMinQtyError: String? = null,
    val wholesalePriceError: String? = null,
    val boxUnitConflictError: String? = null,
    val piecesPerBoxError: String? = null,
    val boxPriceError: String? = null,
    val boxMrpError: String? = null,
    val bulkUnitError: String? = null,
    val bulkQtyError: String? = null,
    val bulkPriceError: String? = null,
    val bulkMrpError: String? = null,
    val bulkBarcodeError: String? = null,
    val extraBulkUnitErrors: Map<Int, String> = emptyMap(),
    val extraBulkQtyErrors: Map<Int, String> = emptyMap(),
    val extraBulkPriceErrors: Map<Int, String> = emptyMap(),
    val extraBulkMrpErrors: Map<Int, String> = emptyMap(),
    val extraBulkBarcodeErrors: Map<Int, String> = emptyMap(),
    val onlineMinOrderError: String? = null,
    val onlineMaxOrderError: String? = null,
    val variantNameErrors: Map<Int, String> = emptyMap(),
    val variantPriceErrors: Map<Int, String> = emptyMap(),
    val variantCostMrpErrors: Map<Int, String> = emptyMap(),
    val variantPackQtyErrors: Map<Int, String> = emptyMap(),
    val variantBarcodeErrors: Map<Int, String> = emptyMap()
) {
    val hasSecondaryError: Boolean
        get() = secondaryUnitError != null ||
            secondaryRatioError != null ||
            secondaryPackPriceError != null ||
            secondaryBarcodeError != null

    val hasWholesaleError: Boolean
        get() = wholesaleMinQtyError != null || wholesalePriceError != null

    val hasBoxError: Boolean
        get() = boxUnitConflictError != null || piecesPerBoxError != null || boxPriceError != null || boxMrpError != null

    val hasBulkError: Boolean
        get() = bulkUnitError != null ||
            bulkQtyError != null ||
            bulkPriceError != null ||
            bulkMrpError != null ||
            bulkBarcodeError != null ||
            extraBulkUnitErrors.isNotEmpty() ||
            extraBulkQtyErrors.isNotEmpty() ||
            extraBulkPriceErrors.isNotEmpty() ||
            extraBulkMrpErrors.isNotEmpty() ||
            extraBulkBarcodeErrors.isNotEmpty()

    val hasOnlineError: Boolean
        get() = onlineMinOrderError != null || onlineMaxOrderError != null

    val hasVariantsError: Boolean
        get() = variantNameErrors.isNotEmpty() ||
            variantPriceErrors.isNotEmpty() ||
            variantCostMrpErrors.isNotEmpty() ||
            variantPackQtyErrors.isNotEmpty() ||
            variantBarcodeErrors.isNotEmpty()

    val hasAnyError: Boolean
        get() = hasSecondaryError || hasWholesaleError || hasBoxError || hasBulkError || hasOnlineError || hasVariantsError

    val firstErrorField: ProductFormErrorField?
        get() = when {
            hasSecondaryError -> ProductFormErrorField.MORE_SECONDARY
            hasWholesaleError -> ProductFormErrorField.MORE_WHOLESALE
            hasBoxError -> ProductFormErrorField.MORE_BOX
            hasBulkError -> ProductFormErrorField.MORE_BULK
            hasOnlineError -> ProductFormErrorField.MORE_ONLINE
            hasVariantsError -> ProductFormErrorField.MORE_VARIANTS
            else -> null
        }

    val firstErrorMessage: String?
        get() = secondaryUnitError
            ?: secondaryRatioError
            ?: secondaryPackPriceError
            ?: secondaryBarcodeError
            ?: wholesaleMinQtyError
            ?: wholesalePriceError
            ?: boxUnitConflictError
            ?: piecesPerBoxError
            ?: boxPriceError
            ?: boxMrpError
            ?: bulkUnitError
            ?: bulkQtyError
            ?: bulkPriceError
            ?: bulkMrpError
            ?: bulkBarcodeError
            ?: extraBulkUnitErrors.entries.minByOrNull { it.key }?.value
            ?: extraBulkQtyErrors.entries.minByOrNull { it.key }?.value
            ?: extraBulkPriceErrors.entries.minByOrNull { it.key }?.value
            ?: extraBulkMrpErrors.entries.minByOrNull { it.key }?.value
            ?: extraBulkBarcodeErrors.entries.minByOrNull { it.key }?.value
            ?: onlineMinOrderError
            ?: onlineMaxOrderError
            ?: variantBarcodeErrors.entries.minByOrNull { it.key }?.value
            ?: variantNameErrors.entries.minByOrNull { it.key }?.value
            ?: variantPriceErrors.entries.minByOrNull { it.key }?.value
            ?: variantPackQtyErrors.entries.minByOrNull { it.key }?.value
            ?: variantCostMrpErrors.entries.minByOrNull { it.key }?.value
}

data class BarcodeConflicts(
    val mainConflictMessage: String? = null,
    val variantConflictMessages: Map<Int, String> = emptyMap(),
    val primaryBulkConflictMessage: String? = null,
    val extraBulkConflictMessages: Map<Int, String> = emptyMap(),
    val secondaryConflictMessage: String? = null
) {
    val hasAnyConflict: Boolean
        get() = mainConflictMessage != null ||
            variantConflictMessages.isNotEmpty() ||
            primaryBulkConflictMessage != null ||
            extraBulkConflictMessages.isNotEmpty() ||
            secondaryConflictMessage != null
}

data class VariantInputSnapshot(
    val name: String,
    val barcode: String,
    val sellingPriceText: String,
    val costPriceText: String,
    val mrpText: String,
    val packQtyText: String = "1",
    val unitLabel: String = ""
)

data class BulkTierInputSnapshot(
    val unitType: String = "",
    val quantityText: String = "",
    val priceText: String = "",
    val mrpText: String = "",
    val barcode: String = ""
)

enum class FormSectionTarget {
    QUICK_ADD,
    MORE_DETAILS
}

data class ProductValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val targetSection: FormSectionTarget = FormSectionTarget.QUICK_ADD,
    val moreDetailsErrors: MoreDetailsFieldErrors = MoreDetailsFieldErrors(),
    val quickAddErrors: QuickAddFieldErrors = QuickAddFieldErrors(),
    val firstErrorField: ProductFormErrorField? = null
)

object ProductFormValidator {

    val PRIMARY_UNIT_OPTIONS = listOf("piece", "packet", "bottle", "kg", "gm", "liter", "ml", "box", "strip")
    val SECONDARY_UNIT_OPTIONS = listOf("packet", "strip", "pack", "pouch", "sachet", "dozen")
    val BULK_UNIT_OPTIONS = listOf(
        "packet", "pouch", "jar", "bottle", "bag",
        "carton", "tin", "sack", "case", "bundle", "crate", "bale"
    )
    val VARIANT_UNIT_OPTIONS = listOf("piece", "packet", "pouch", "bottle", "jar", "box", "kg", "gm", "liter", "ml")
    val PREDEFINED_CATEGORIES = listOf(
        "Staples", "Tobacco", "Personal Care", "Snacks", "Dairy",
        "Beverages", "Spices", "Oil & Ghee", "Cleaning", "Stationery", "Other"
    )

    private val VARIANT_BARCODE_REGEX = Regex("\"barcode\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val INVARIANT_UNITS = setOf("kg", "gm", "g", "ml", "l", "ltr", "pcs", "dozen", "dz")

    fun formatCleanNumber(value: Double): String {
        if (value <= 0.0) return ""
        return if (value % 1.0 == 0.0) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }

    fun formatCostCleanNumber(value: Double): String {
        return PurchaseBillHelper.formatCostNumber(value)
    }

    /**
     * Returns true when a numeric input string is non-blank and not just a zero placeholder
     * (e.g., "0", "0.0", "0.00") so an accidental "0" in an unused optional packaging field
     * is treated as unconfigured rather than an incomplete tier.
     */
    fun hasMeaningfulNumericInput(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val parsed = trimmed.toDoubleOrNull()
        return parsed == null || parsed != 0.0
    }

    fun pluralizeUnit(unit: String, count: Double = 2.0): String {
        val clean = unit.trim().ifBlank { "piece" }
        if (count == 1.0) return clean
        val lower = clean.lowercase(Locale.ROOT)
        if (lower in INVARIANT_UNITS) return clean
        if (lower.endsWith("s") && !lower.endsWith("ss")) return clean
        return when {
            lower.endsWith("x") || lower.endsWith("ch") || lower.endsWith("sh") || lower.endsWith("ss") -> "${clean}es"
            else -> "${clean}s"
        }
    }

    /**
     * Existing Product / Firestore schema stores a non-box secondary pack price (e.g., Gold Flake packet = ₹95)
     * in `boxPrice` when `piecesPerBox == 0`. Preserve that exact mapping without changing Firestore fields.
     */
    fun resolveInitialSecondaryAndBoxPrices(product: Product?): Pair<String, String> {
        if (product == null) return "" to ""
        val isSecondaryStoredInBoxPrice = product.secondaryUnitType.isNotBlank() &&
            product.piecesPerBox <= 0 &&
            product.boxMrp <= 0.0 &&
            product.boxPrice > 0.0
        return if (isSecondaryStoredInBoxPrice) {
            formatCleanNumber(product.boxPrice) to ""
        } else {
            "" to formatCleanNumber(product.boxPrice)
        }
    }

    fun resolveSavedBoxPrice(
        boxPrice: Double,
        piecesPerBox: Int,
        secondaryPackPrice: Double
    ): Double {
        return when {
            boxPrice > 0.0 || piecesPerBox > 0 -> boxPrice
            secondaryPackPrice > 0.0 -> secondaryPackPrice
            else -> 0.0
        }
    }

    fun formatStockQuantity(currentStock: Double): String {
        val safeStock = currentStock.coerceAtLeast(0.0)
        return if (safeStock <= 0.0) "0" else formatCleanNumber(safeStock)
    }

    fun resolveInitialOnlineMaxOrder(
        initialProduct: Product?,
        isEditMode: Boolean
    ): SyncedMaxOrderResult {
        val safeStock = (initialProduct?.currentStock ?: 0.0).coerceAtLeast(0.0)
        val stockText = formatStockQuantity(safeStock)
        if (!isEditMode || initialProduct == null) {
            return SyncedMaxOrderResult(
                maxOrderText = stockText,
                isAutoSynced = true,
                wasClamped = false
            )
        }
        val savedMax = initialProduct.onlineMaxOrderQty
        return when {
            safeStock <= 0.0 -> SyncedMaxOrderResult(
                maxOrderText = "0",
                isAutoSynced = true,
                wasClamped = false
            )
            savedMax <= 0.0 || savedMax >= safeStock - 0.0001 -> SyncedMaxOrderResult(
                maxOrderText = stockText,
                isAutoSynced = true,
                wasClamped = false
            )
            else -> SyncedMaxOrderResult(
                maxOrderText = formatCleanNumber(savedMax),
                isAutoSynced = false,
                wasClamped = false
            )
        }
    }

    fun syncOnlineMaxOrderWithStock(
        currentMaxOrderText: String,
        currentStock: Double,
        isAutoSynced: Boolean
    ): SyncedMaxOrderResult {
        val safeStock = currentStock.coerceAtLeast(0.0)
        val stockText = formatStockQuantity(safeStock)
        val parsedCurrent = currentMaxOrderText.trim().toDoubleOrNull()

        if (isAutoSynced ||
            currentMaxOrderText.isBlank() ||
            (safeStock > 0.0 && (parsedCurrent == null || parsedCurrent <= 0.0))
        ) {
            return SyncedMaxOrderResult(
                maxOrderText = stockText,
                isAutoSynced = true,
                wasClamped = false
            )
        }

        val clamped = clampOnlineMaxOrderQty(currentMaxOrderText, safeStock)
        return if (clamped.wasClamped) {
            SyncedMaxOrderResult(
                maxOrderText = clamped.clampedText,
                isAutoSynced = true,
                wasClamped = true
            )
        } else {
            val matchesStock = (safeStock <= 0.0 && clamped.clampedValue <= 0.0) ||
                (safeStock > 0.0 && kotlin.math.abs(clamped.clampedValue - safeStock) <= 0.0001)
            SyncedMaxOrderResult(
                maxOrderText = clamped.clampedText,
                isAutoSynced = matchesStock,
                wasClamped = false
            )
        }
    }

    fun clampOnlineMaxOrderQty(
        requestedText: String,
        currentStock: Double
    ): ClampedMaxOrderResult {
        val trimmed = requestedText.trim()
        if (trimmed.isEmpty()) {
            return ClampedMaxOrderResult(clampedText = "", clampedValue = 0.0, wasClamped = false)
        }
        val parsed = trimmed.toDoubleOrNull()
            ?: return ClampedMaxOrderResult(clampedText = trimmed, clampedValue = 0.0, wasClamped = false)
        val safeStock = currentStock.coerceAtLeast(0.0)
        return if (parsed > safeStock) {
            val formatted = if (safeStock <= 0.0) "0" else formatCleanNumber(safeStock)
            ClampedMaxOrderResult(
                clampedText = formatted,
                clampedValue = safeStock,
                wasClamped = true
            )
        } else {
            ClampedMaxOrderResult(
                clampedText = trimmed,
                clampedValue = parsed,
                wasClamped = false
            )
        }
    }

    fun calculatePricingMetrics(
        sellingPrice: Double,
        costPrice: Double,
        mrp: Double
    ): PricingMetrics {
        val hasCost = costPrice > 0.0
        val hasMrp = mrp > 0.0
        val profitAmount = if (sellingPrice > 0.0 && hasCost) sellingPrice - costPrice else 0.0
        val marginPercent = if (sellingPrice > 0.0 && hasCost) {
            ((sellingPrice - costPrice) / sellingPrice) * 100.0
        } else 0.0
        val markupPercent = if (sellingPrice > 0.0 && hasCost) {
            ((sellingPrice - costPrice) / costPrice) * 100.0
        } else 0.0
        val discountFromMrp = if (sellingPrice > 0.0 && hasMrp && sellingPrice < mrp) {
            ((mrp - sellingPrice) / mrp) * 100.0
        } else 0.0
        val customerSavings = if (sellingPrice > 0.0 && hasMrp && sellingPrice < mrp) {
            mrp - sellingPrice
        } else 0.0

        return PricingMetrics(
            profitAmount = profitAmount,
            marginPercent = marginPercent,
            markupPercent = markupPercent,
            discountFromMrpPercent = discountFromMrp,
            hasCost = hasCost,
            hasMrp = hasMrp,
            isSellingBelowCost = sellingPrice > 0.0 && hasCost && sellingPrice < costPrice,
            isSellingAboveMrp = sellingPrice > 0.0 && hasMrp && sellingPrice > mrp,
            customerSavingsAmount = customerSavings
        )
    }

    fun calculatePackProfitMetrics(
        packPrice: Double,
        packQuantity: Double,
        baseCostPrice: Double,
        retailSellingPrice: Double = 0.0
    ): TierProfitMetrics? {
        if (packPrice <= 0.0 || packQuantity <= 0.0) return null
        val perUnitRate = packPrice / packQuantity
        val hasCost = baseCostPrice > 0.0
        val totalCost = if (hasCost) baseCostPrice * packQuantity else null
        val packProfit = if (totalCost != null) packPrice - totalCost else null
        val perUnitProfit = if (hasCost) perUnitRate - baseCostPrice else null
        val marginPct = if (packProfit != null) (packProfit / packPrice) * 100.0 else null
        val isBelowCost = totalCost != null && packPrice + 0.0001 < totalCost
        val discountVsRetail = if (retailSellingPrice > 0.0 && perUnitRate < retailSellingPrice) {
            ((retailSellingPrice - perUnitRate) / retailSellingPrice) * 100.0
        } else null
        val isHigherThanRetail = retailSellingPrice > 0.0 && perUnitRate > retailSellingPrice + 0.0001

        return TierProfitMetrics(
            perUnitRate = perUnitRate,
            totalCostAmount = totalCost,
            packProfitAmount = packProfit,
            perUnitProfitAmount = perUnitProfit,
            marginPercent = marginPct,
            discountVsRetailPercent = discountVsRetail,
            isHigherThanRetail = isHigherThanRetail,
            isSellingBelowCost = isBelowCost
        )
    }

    fun formatPackProfitBadgeText(
        metrics: TierProfitMetrics,
        packUnitLabel: String,
        baseUnitLabel: String,
        isBn: Boolean,
        isSingleBaseUnit: Boolean = false,
        packQuantity: Double? = null
    ): String {
        val packProfit = metrics.packProfitAmount
        val unitProfit = metrics.perUnitProfitAmount
        val margin = metrics.marginPercent
        if (packProfit == null || unitProfit == null || margin == null) {
            return if (isBn) "লাভ দেখতে উপরে কেনা দাম ₹ দিন" else "Enter Cost ₹ above to see profit"
        }
        val rawPack = packUnitLabel.trim().ifBlank { if (isBn) "প্যাক" else "pack" }
        val cleanBase = baseUnitLabel.trim().ifBlank { if (isBn) "পিস" else "piece" }
        val cleanPack = if (!isSingleBaseUnit && rawPack.equals(cleanBase, ignoreCase = true)) {
            if (packQuantity != null && packQuantity > 0.0) {
                val qtyStr = formatCleanNumber(packQuantity)
                if (isBn) "$qtyStr $cleanBase প্যাক" else "$qtyStr $cleanBase pack"
            } else {
                if (isBn) "প্যাক" else "pack"
            }
        } else {
            rawPack
        }
        val packProfStr = String.format(Locale.US, "%.2f", kotlin.math.abs(packProfit))
        val unitProfStr = String.format(Locale.US, "%.2f", kotlin.math.abs(unitProfit))
        val marginStr = String.format(Locale.US, "%.1f", margin)

        return if (metrics.isSellingBelowCost) {
            if (isSingleBaseUnit) {
                if (isBn) "ক্ষতি ₹$unitProfStr/$cleanBase ($marginStr% • কেনা দামের নিচে!)"
                else "Loss ₹$unitProfStr/$cleanBase ($marginStr% • Below cost!)"
            } else {
                if (isBn) "ক্ষতি ₹$packProfStr/$cleanPack • ₹$unitProfStr/$cleanBase ($marginStr% • কেনা দামের নিচে!)"
                else "Loss ₹$packProfStr/$cleanPack • ₹$unitProfStr/$cleanBase ($marginStr% • Below cost!)"
            }
        } else {
            if (isSingleBaseUnit) {
                if (isBn) "লাভ ₹$unitProfStr/$cleanBase ($marginStr% মার্জিন)"
                else "Profit ₹$unitProfStr/$cleanBase ($marginStr% margin)"
            } else {
                if (isBn) "লাভ ₹$packProfStr/$cleanPack • ₹$unitProfStr/$cleanBase ($marginStr% মার্জিন)"
                else "Profit ₹$packProfStr/$cleanPack • ₹$unitProfStr/$cleanBase ($marginStr% margin)"
            }
        }
    }

    fun calculateTierRates(
        sellingPrice: Double,
        costPrice: Double,
        piecesPerBox: Int,
        boxPrice: Double,
        bulkQuantity: Double,
        bulkPrice: Double,
        wholesalePrice: Double,
        secondaryUnitRatio: Double = 0.0,
        secondaryPackPrice: Double = 0.0
    ): TierRates {
        val boxMetrics = calculatePackProfitMetrics(
            packPrice = boxPrice,
            packQuantity = piecesPerBox.toDouble(),
            baseCostPrice = costPrice,
            retailSellingPrice = sellingPrice
        )
        val bulkMetrics = calculatePackProfitMetrics(
            packPrice = bulkPrice,
            packQuantity = bulkQuantity,
            baseCostPrice = costPrice,
            retailSellingPrice = sellingPrice
        )
        val secondaryMetrics = calculatePackProfitMetrics(
            packPrice = secondaryPackPrice,
            packQuantity = secondaryUnitRatio,
            baseCostPrice = costPrice,
            retailSellingPrice = sellingPrice
        )
        val wholesaleMetrics = calculatePackProfitMetrics(
            packPrice = wholesalePrice,
            packQuantity = 1.0,
            baseCostPrice = costPrice,
            retailSellingPrice = sellingPrice
        )

        return TierRates(
            boxPerPieceRate = boxMetrics?.perUnitRate,
            boxDiscountVsRetailPercent = boxMetrics?.discountVsRetailPercent,
            bulkPerUnitRate = bulkMetrics?.perUnitRate,
            bulkDiscountVsRetailPercent = bulkMetrics?.discountVsRetailPercent,
            wholesaleDiscountVsRetailPercent = wholesaleMetrics?.discountVsRetailPercent,
            wholesaleProfitPerUnit = wholesaleMetrics?.perUnitProfitAmount,
            secondaryPerUnitRate = secondaryMetrics?.perUnitRate,
            secondaryDiscountVsRetailPercent = secondaryMetrics?.discountVsRetailPercent,
            isSecondaryPackRateHigherThanRetail = secondaryMetrics?.isHigherThanRetail ?: false,
            isBoxRateHigherThanRetail = boxMetrics?.isHigherThanRetail ?: false,
            isBulkRateHigherThanRetail = bulkMetrics?.isHigherThanRetail ?: false,
            secondaryPackProfit = secondaryMetrics?.packProfitAmount,
            secondaryPerUnitProfit = secondaryMetrics?.perUnitProfitAmount,
            secondaryMarginPercent = secondaryMetrics?.marginPercent,
            isSecondaryBelowCost = secondaryMetrics?.isSellingBelowCost ?: false,
            wholesaleMarginPercent = wholesaleMetrics?.marginPercent,
            isWholesaleBelowCost = wholesaleMetrics?.isSellingBelowCost ?: false,
            boxPackProfit = boxMetrics?.packProfitAmount,
            boxPerPieceProfit = boxMetrics?.perUnitProfitAmount,
            boxMarginPercent = boxMetrics?.marginPercent,
            isBoxBelowCost = boxMetrics?.isSellingBelowCost ?: false,
            bulkPackProfit = bulkMetrics?.packProfitAmount,
            bulkPerUnitProfit = bulkMetrics?.perUnitProfitAmount,
            bulkMarginPercent = bulkMetrics?.marginPercent,
            isBulkBelowCost = bulkMetrics?.isSellingBelowCost ?: false
        )
    }

    /**
     * Suggests a Bengali name from [englishName] without ever overwriting a Bengali name
     * that the user manually typed.
     */
    fun resolveAutoBengaliName(
        englishName: String,
        currentBengaliName: String,
        userEditedBengali: Boolean
    ): String {
        if (userEditedBengali && currentBengaliName.isNotBlank()) {
            return currentBengaliName
        }
        val suggestion = BengaliTransliterator.suggestBengaliName(englishName)
        return suggestion.ifBlank { currentBengaliName }
    }

    fun formatExpiryCountdown(
        expiryDate: String,
        isBn: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): ExpiryCountdownDisplay? {
        if (expiryDate.isBlank()) return null
        val parsed = ExpiryUtils.parseExpiry(expiryDate, nowMillis = nowMillis) ?: return null
        val days = parsed.daysRemaining
        val text = when {
            days < 0 -> {
                val ago = -days
                if (isBn) {
                    "মেয়াদ শেষ হয়েছে ($ago দিন আগে)"
                } else {
                    if (ago == 1) "Expired 1 day ago" else "Expired $ago days ago"
                }
            }
            days == 0 -> if (isBn) "আজই মেয়াদ শেষ" else "Expires today"
            days == 1 -> if (isBn) "১ দিনে মেয়াদ শেষ হবে" else "Expires in 1 day"
            else -> if (isBn) "$days দিনে মেয়াদ শেষ হবে" else "Expires in $days days"
        }
        return ExpiryCountdownDisplay(text = text, urgency = parsed.urgency)
    }

    fun formatSecondarySummary(
        secondaryUnitType: String,
        secondaryUnitRatio: String,
        secondaryPackPrice: String,
        baseUnit: String,
        isBn: Boolean
    ): String {
        val unit = secondaryUnitType.trim()
        val ratio = secondaryUnitRatio.trim().toDoubleOrNull()
        val price = secondaryPackPrice.trim().toDoubleOrNull()
        if (unit.isEmpty() && secondaryUnitRatio.isBlank() && secondaryPackPrice.isBlank()) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val cleanUnit = unit.ifBlank { if (isBn) "প্যাক" else "pack" }
        val basePlural = pluralizeUnit(baseUnit, ratio ?: 2.0)
        return buildString {
            append(cleanUnit)
            if (ratio != null && ratio > 0.0) {
                append(" = ${formatCleanNumber(ratio)} $basePlural")
            }
            if (price != null && price > 0.0) {
                append(", ₹${formatCleanNumber(price)}")
            }
        }
    }

    fun formatWholesaleSummary(
        wholesaleMinQty: String = "",
        wholesalePrice: String,
        baseUnit: String,
        isBn: Boolean
    ): String {
        if (!hasMeaningfulNumericInput(wholesalePrice)) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val price = wholesalePrice.trim().toDoubleOrNull()
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        return when {
            price != null && price > 0.0 -> {
                if (isBn) "₹${formatCleanNumber(price)}/$cleanBase"
                else "₹${formatCleanNumber(price)}/$cleanBase"
            }
            else -> if (isBn) "অসম্পূর্ণ" else "Incomplete"
        }
    }

    fun formatBoxSummary(
        piecesPerBox: String,
        boxPrice: String,
        boxMrp: String,
        baseUnit: String,
        isBn: Boolean
    ): String {
        if (piecesPerBox.isBlank() && boxPrice.isBlank() && boxMrp.isBlank()) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val pcs = piecesPerBox.trim().toIntOrNull()
        val price = boxPrice.trim().toDoubleOrNull()
        val basePlural = pluralizeUnit(baseUnit, (pcs ?: 2).toDouble())
        return when {
            pcs != null && pcs > 0 && price != null && price > 0.0 -> {
                val perPc = String.format(Locale.US, "%.2f", price / pcs)
                if (isBn) "box = $pcs $basePlural, ₹${formatCleanNumber(price)} (₹$perPc/পিস)"
                else "box = $pcs $basePlural, ₹${formatCleanNumber(price)} (₹$perPc/${baseUnit.trim().ifBlank { "piece" }})"
            }
            else -> if (isBn) "অসম্পূর্ণ" else "Incomplete"
        }
    }

    fun formatBulkSummary(
        bulkUnitType: String,
        bulkQuantity: String,
        bulkPrice: String,
        baseUnit: String,
        isBn: Boolean,
        extraTierCount: Int = 0
    ): String {
        if (bulkUnitType.isBlank() && bulkQuantity.isBlank() && bulkPrice.isBlank() && extraTierCount <= 0) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val unit = bulkUnitType.trim().ifBlank { if (isBn) "বাল্ক" else "bulk" }
        val qty = bulkQuantity.trim().toDoubleOrNull()
        val price = bulkPrice.trim().toDoubleOrNull()
        val basePlural = pluralizeUnit(baseUnit, qty ?: 2.0)
        val extraSuffix = if (extraTierCount > 0) {
            if (isBn) " (+$extraTierCount আরও)" else " (+$extraTierCount more)"
        } else ""
        return when {
            qty != null && qty > 0.0 && price != null && price > 0.0 -> {
                "$unit = ${formatCleanNumber(qty)} $basePlural, ₹${formatCleanNumber(price)}$extraSuffix"
            }
            extraTierCount > 0 -> if (isBn) "$extraTierCount প্যাক স্তর" else "$extraTierCount pack tier(s)"
            else -> if (isBn) "$unit (অসম্পূর্ণ)" else "$unit (incomplete)"
        }
    }

    fun formatOnlineSummary(
        isOnlineVisible: Boolean,
        minOrderQty: String,
        maxOrderQty: String,
        baseUnit: String,
        isBn: Boolean
    ): String {
        if (!isOnlineVisible) {
            return if (isBn) "লুকানো (বন্ধ)" else "Hidden (OFF)"
        }
        val minStr = minOrderQty.trim().ifBlank { "1" }
        val maxStr = maxOrderQty.trim().ifBlank { "0" }
        val basePlural = pluralizeUnit(baseUnit)
        return if (isBn) "চালু • অর্ডার $minStr–$maxStr $basePlural" else "Visible • Order $minStr–$maxStr $basePlural"
    }

    fun formatVariantsSummary(
        variantNames: List<String>,
        isBn: Boolean
    ): String {
        if (variantNames.isEmpty()) {
            return if (isBn) "কোনো ভেরিয়েন্ট নেই" else "No variants"
        }
        if (variantNames.size == 1) {
            val singleName = variantNames.first().trim()
            return if (singleName.isNotEmpty()) {
                if (isBn) "১ ভেরিয়েন্ট: $singleName" else "1 variant: $singleName"
            } else {
                if (isBn) "১ ভেরিয়েন্ট" else "1 variant"
            }
        }
        return if (isBn) "${variantNames.size} ভেরিয়েন্ট" else "${variantNames.size} variants"
    }

    fun validateMoreDetailsFields(
        unitType: String,
        sellingPrice: Double,
        currentStock: Double,
        secondaryUnitType: String,
        secondaryUnitRatioText: String,
        secondaryPackPriceText: String,
        wholesaleMinQtyText: String,
        wholesalePriceText: String,
        piecesPerBoxText: String,
        boxPriceText: String,
        boxMrpText: String,
        bulkUnitType: String,
        bulkQuantityText: String,
        bulkPriceText: String,
        isOnlineVisible: Boolean,
        onlineMinOrderQtyText: String,
        onlineMaxOrderQtyText: String,
        variants: List<VariantInputSnapshot>,
        variantBarcodeConflicts: Map<Int, String> = emptyMap(),
        isBengali: Boolean = false,
        bulkMrpText: String = "",
        bulkBarcodeText: String = "",
        bulkBarcodeConflict: String? = null,
        extraBulkTiers: List<BulkTierInputSnapshot> = emptyList(),
        extraBulkBarcodeConflicts: Map<Int, String> = emptyMap(),
        secondaryBarcodeText: String = "",
        secondaryBarcodeConflict: String? = null
    ): MoreDetailsFieldErrors {
        val primaryNorm = unitType.trim().lowercase(Locale.ROOT)
        val secondaryNorm = secondaryUnitType.trim().lowercase(Locale.ROOT)
        val bulkNorm = bulkUnitType.trim().lowercase(Locale.ROOT)

        val secondaryUsed = secondaryUnitType.isNotBlank() ||
            hasMeaningfulNumericInput(secondaryUnitRatioText) ||
            hasMeaningfulNumericInput(secondaryPackPriceText) ||
            secondaryBarcodeText.isNotBlank()
        val wholesaleUsed = hasMeaningfulNumericInput(wholesalePriceText)
        val boxUsed = hasMeaningfulNumericInput(piecesPerBoxText) ||
            hasMeaningfulNumericInput(boxPriceText) ||
            hasMeaningfulNumericInput(boxMrpText)
        val bulkUsed = bulkUnitType.isNotBlank() ||
            hasMeaningfulNumericInput(bulkQuantityText) ||
            hasMeaningfulNumericInput(bulkPriceText) ||
            hasMeaningfulNumericInput(bulkMrpText) ||
            bulkBarcodeText.isNotBlank()

        var secondaryUnitError: String? = null
        var secondaryRatioError: String? = null
        var secondaryPackPriceError: String? = null
        val secondaryBarcodeError: String? = secondaryBarcodeConflict
        var wholesaleMinQtyError: String? = null
        var wholesalePriceError: String? = null
        var boxUnitConflictError: String? = null
        var piecesPerBoxError: String? = null
        var boxPriceError: String? = null
        var boxMrpError: String? = null
        var bulkUnitError: String? = null
        var bulkQtyError: String? = null
        var bulkPriceError: String? = null
        var bulkMrpError: String? = null
        val bulkBarcodeError: String? = bulkBarcodeConflict
        val extraBulkUnitErrors = mutableMapOf<Int, String>()
        val extraBulkQtyErrors = mutableMapOf<Int, String>()
        val extraBulkPriceErrors = mutableMapOf<Int, String>()
        val extraBulkMrpErrors = mutableMapOf<Int, String>()
        var onlineMinOrderError: String? = null
        var onlineMaxOrderError: String? = null

        // 1. Secondary Packaging validation
        if (secondaryUsed) {
            if (secondaryUnitType.isBlank()) {
                secondaryUnitError = if (isBengali) "প্যাক এককের নাম দিন" else "Pack unit is required"
            } else if (primaryNorm.isNotEmpty() && secondaryNorm == primaryNorm) {
                secondaryUnitError = if (isBengali) {
                    "মূল এককের সাথে একই নাম ব্যবহার করা যাবে না"
                } else {
                    "Cannot be the same as Primary Unit (${unitType.trim()})"
                }
            } else if (boxUsed && secondaryNorm == "box") {
                secondaryUnitError = if (isBengali) {
                    "'box' ইতিমধ্যে বক্স প্যাকেজিংয়ে ব্যবহৃত হচ্ছে"
                } else {
                    "'box' is already used by Box Packaging Tier"
                }
            } else if (bulkNorm.isNotEmpty() && secondaryNorm == bulkNorm) {
                secondaryUnitError = if (isBengali) {
                    "বাল্ক এককের সাথে একই নাম ব্যবহার করা যাবে না"
                } else {
                    "Already used in Bulk Packaging"
                }
            }

            if (secondaryUnitRatioText.isBlank()) {
                secondaryRatioError = if (isBengali) "প্রতি প্যাকের পরিমাণ দিন" else "Qty per Pack is required"
            } else {
                val parsedRatio = secondaryUnitRatioText.trim().toDoubleOrNull()
                if (parsedRatio == null || parsedRatio <= 0.0) {
                    secondaryRatioError = if (isBengali) "পরিমাণ ০-এর বেশি হতে হবে (যেমন ০.৫ বা ১০)" else "Qty must be > 0 (e.g. 0.5 or 10)"
                }
            }

            if (secondaryPackPriceText.isNotBlank()) {
                val parsedPackPrice = secondaryPackPriceText.trim().toDoubleOrNull()
                if (parsedPackPrice == null || parsedPackPrice <= 0.0) {
                    secondaryPackPriceError = if (isBengali) "সঠিক প্যাক দাম দিন (> ০)" else "Pack price must be > 0"
                }
            }
        }

        // 2. Wholesale Pricing Tier validation (no Min Qty requirement — only Wholesale ₹ is validated)
        if (wholesaleUsed) {
            val parsedWsPrice = wholesalePriceText.trim().toDoubleOrNull()
            if (parsedWsPrice == null || parsedWsPrice <= 0.0) {
                wholesalePriceError = if (isBengali) "সঠিক পাইকারি দাম দিন (> ০)" else "Wholesale price must be > 0"
            } else if (sellingPrice > 0.0 && parsedWsPrice >= sellingPrice) {
                val sellStr = formatCleanNumber(sellingPrice)
                wholesalePriceError = if (isBengali) {
                    "বিক্রি দামের (₹$sellStr) চেয়ে কম হতে হবে"
                } else {
                    "Must be less than selling price (₹$sellStr)"
                }
            }
        }

        // 3. Box Packaging Tier validation
        if (boxUsed) {
            if (primaryNorm == "box") {
                boxUnitConflictError = if (isBengali) {
                    "মূল একক ইতিমধ্যে 'box' — একই একক দুবার ব্যবহার করা যাবে না"
                } else {
                    "Primary Unit is already 'box' — choose a different primary unit"
                }
            }

            if (piecesPerBoxText.isBlank()) {
                piecesPerBoxError = if (isBengali) "প্রতি বক্সে পিস সংখ্যা দিন" else "Pieces / Box is required"
            } else {
                val parsedPcs = piecesPerBoxText.trim().toIntOrNull()
                if (parsedPcs == null || parsedPcs < 2) {
                    piecesPerBoxError = if (isBengali) "কমপক্ষে ২ হতে হবে" else "Pieces / Box must be at least 2"
                }
            }

            val parsedBoxPrice = boxPriceText.trim().toDoubleOrNull()
            if (boxPriceText.isBlank()) {
                boxPriceError = if (isBengali) "বক্সের দাম দিন" else "Box Price is required"
            } else if (parsedBoxPrice == null || parsedBoxPrice <= 0.0) {
                boxPriceError = if (isBengali) "সঠিক বক্স দাম দিন (> ০)" else "Box Price must be > 0"
            }

            if (hasMeaningfulNumericInput(boxMrpText)) {
                val parsedBoxMrp = boxMrpText.trim().toDoubleOrNull()
                if (parsedBoxMrp == null || parsedBoxMrp < 0.0) {
                    boxMrpError = if (isBengali) "সঠিক বক্স MRP দিন" else "Enter a valid Box MRP"
                } else if (parsedBoxPrice != null && parsedBoxPrice > 0.0 && parsedBoxMrp < parsedBoxPrice) {
                    val bpStr = formatCleanNumber(parsedBoxPrice)
                    boxMrpError = if (isBengali) {
                        "বক্স MRP বক্স দামের (₹$bpStr) চেয়ে কম হতে পারে না"
                    } else {
                        "Box MRP must be ≥ Box Price (₹$bpStr)"
                    }
                }
            }
        }

        // 4. Bulk / Pack Packaging Tier validation (allows fractional quantities like 0.5 kg packet)
        if (bulkUsed) {
            if (bulkUnitType.isBlank()) {
                bulkUnitError = if (isBengali) "প্যাক/বাল্ক এককের নাম দিন" else "Pack / Bulk unit is required"
            } else if (primaryNorm.isNotEmpty() && bulkNorm == primaryNorm) {
                bulkUnitError = if (isBengali) {
                    "মূল এককের সাথে একই নাম ব্যবহার করা যাবে না"
                } else {
                    "Cannot be the same as Primary Unit (${unitType.trim()})"
                }
            } else if (secondaryNorm.isNotEmpty() && bulkNorm == secondaryNorm) {
                bulkUnitError = if (isBengali) {
                    "সেকেন্ডারি এককের সাথে একই নাম ব্যবহার করা যাবে না"
                } else {
                    "Already used in Secondary Packaging"
                }
            } else if (boxUsed && bulkNorm == "box") {
                bulkUnitError = if (isBengali) {
                    "'box' ইতিমধ্যে বক্স প্যাকেজিংয়ে ব্যবহৃত হচ্ছে"
                } else {
                    "'box' is already used by Box Packaging Tier"
                }
            }

            if (bulkQuantityText.isBlank()) {
                bulkQtyError = if (isBengali) "প্যাক পরিমাণ দিন" else "Bulk Qty is required"
            } else {
                val parsedBulkQty = bulkQuantityText.trim().toDoubleOrNull()
                if (parsedBulkQty == null || parsedBulkQty <= 0.0) {
                    bulkQtyError = if (isBengali) "পরিমাণ ০-এর বেশি হতে হবে (যেমন ০.৫ বা ১৫)" else "Bulk Qty must be > 0 (e.g. 0.5 or 15)"
                }
            }

            val parsedBulkPrice = bulkPriceText.trim().toDoubleOrNull()
            if (bulkPriceText.isBlank()) {
                bulkPriceError = if (isBengali) "প্যাক/বাল্ক দাম দিন" else "Bulk Price is required"
            } else if (parsedBulkPrice == null || parsedBulkPrice <= 0.0) {
                bulkPriceError = if (isBengali) "সঠিক বাল্ক দাম দিন (> ০)" else "Bulk Price must be > 0"
            }

            if (hasMeaningfulNumericInput(bulkMrpText)) {
                val parsedBulkMrp = bulkMrpText.trim().toDoubleOrNull()
                if (parsedBulkMrp == null || parsedBulkMrp < 0.0) {
                    bulkMrpError = if (isBengali) "সঠিক প্যাক MRP দিন" else "Enter a valid Pack MRP"
                } else if (parsedBulkPrice != null && parsedBulkPrice > 0.0 && parsedBulkMrp < parsedBulkPrice) {
                    val bpStr = formatCleanNumber(parsedBulkPrice)
                    bulkMrpError = if (isBengali) {
                        "MRP দামের (₹$bpStr) চেয়ে কম হতে পারে না"
                    } else {
                        "MRP must be ≥ Bulk Price (₹$bpStr)"
                    }
                }
            }
        }

        // 4b. Extra Bulk / Pack Tiers validation
        extraBulkTiers.forEachIndexed { idx, tier ->
            val hasAny = tier.unitType.isNotBlank() ||
                hasMeaningfulNumericInput(tier.quantityText) ||
                hasMeaningfulNumericInput(tier.priceText) ||
                hasMeaningfulNumericInput(tier.mrpText) ||
                tier.barcode.isNotBlank()
            if (!hasAny) return@forEachIndexed

            val tUnitNorm = tier.unitType.trim().lowercase(Locale.ROOT)
            if (tUnitNorm.isEmpty()) {
                extraBulkUnitErrors[idx] = if (isBengali) "এককের নাম দিন" else "Pack unit is required"
            } else if (primaryNorm.isNotEmpty() && tUnitNorm == primaryNorm) {
                extraBulkUnitErrors[idx] = if (isBengali) {
                    "মূল এককের সাথে একই নাম ব্যবহার করা যাবে না"
                } else {
                    "Cannot match Primary Unit (${unitType.trim()})"
                }
            }

            val tQty = tier.quantityText.trim().toDoubleOrNull()
            if (tier.quantityText.isBlank() || tQty == null || tQty <= 0.0) {
                extraBulkQtyErrors[idx] = if (isBengali) "সঠিক পরিমাণ দিন (> ০)" else "Qty must be > 0"
            }

            val tPrice = tier.priceText.trim().toDoubleOrNull()
            if (tier.priceText.isBlank() || tPrice == null || tPrice <= 0.0) {
                extraBulkPriceErrors[idx] = if (isBengali) "সঠিক দাম দিন (> ০)" else "Price must be > 0"
            }

            if (hasMeaningfulNumericInput(tier.mrpText)) {
                val tMrp = tier.mrpText.trim().toDoubleOrNull()
                if (tMrp == null || tMrp < 0.0) {
                    extraBulkMrpErrors[idx] = if (isBengali) "সঠিক MRP দিন" else "Enter a valid MRP"
                } else if (tPrice != null && tPrice > 0.0 && tMrp < tPrice) {
                    extraBulkMrpErrors[idx] = if (isBengali) {
                        "MRP দামের (₹${formatCleanNumber(tPrice)}) চেয়ে কম হতে পারে না"
                    } else {
                        "MRP must be ≥ Price (₹${formatCleanNumber(tPrice)})"
                    }
                }
            }
        }

        // 5. Online Storefront validation
        if (isOnlineVisible) {
            val minParsed = onlineMinOrderQtyText.trim().toDoubleOrNull()
            val maxParsed = onlineMaxOrderQtyText.trim().toDoubleOrNull()
            val safeStock = currentStock.coerceAtLeast(0.0)

            if (onlineMinOrderQtyText.isNotBlank() && (minParsed == null || minParsed < 0.0)) {
                onlineMinOrderError = if (isBengali) "সঠিক সর্বনিম্ন অর্ডার দিন" else "Enter a valid Min Order Qty"
            }

            if (onlineMaxOrderQtyText.isNotBlank() && (maxParsed == null || maxParsed < 0.0)) {
                onlineMaxOrderError = if (isBengali) "সঠিক সর্বোচ্চ অর্ডার দিন" else "Enter a valid Max Order Qty"
            } else if (maxParsed != null && maxParsed > safeStock) {
                val stockStr = if (safeStock <= 0.0) "0" else formatCleanNumber(safeStock)
                onlineMaxOrderError = if (isBengali) {
                    "স্টকের ($stockStr) বেশি হতে পারে না"
                } else {
                    "Cannot exceed current stock ($stockStr)"
                }
            } else if (safeStock > 0.0) {
                val minVal = minParsed ?: 1.0
                val maxVal = maxParsed ?: safeStock
                if (maxVal <= 0.0) {
                    onlineMaxOrderError = if (isBengali) "সর্বোচ্চ অর্ডার ০-এর বেশি হতে হবে" else "Max Order Qty must be > 0"
                } else if (minVal > maxVal) {
                    onlineMinOrderError = if (isBengali) {
                        "সর্বোচ্চ অর্ডারের চেয়ে বেশি হতে পারে না"
                    } else {
                        "Cannot exceed Max Order Qty"
                    }
                }
            }
        }

        // 6. Barcode Variants validation
        val variantNameErrors = mutableMapOf<Int, String>()
        val variantPriceErrors = mutableMapOf<Int, String>()
        val variantCostMrpErrors = mutableMapOf<Int, String>()
        val variantPackQtyErrors = mutableMapOf<Int, String>()

        variants.forEachIndexed { idx, v ->
            val vSell = v.sellingPriceText.trim().toDoubleOrNull() ?: 0.0
            val vCost = v.costPriceText.trim().toDoubleOrNull() ?: 0.0
            val vMrp = v.mrpText.trim().toDoubleOrNull() ?: 0.0
            val vPackQtyRaw = v.packQtyText.trim()
            val vPackQty = vPackQtyRaw.toDoubleOrNull()
            val hasAnyData = v.name.isNotBlank() || v.barcode.isNotBlank() || vSell > 0.0 || vCost > 0.0 || vMrp > 0.0
            if (hasAnyData && v.name.isBlank()) {
                variantNameErrors[idx] = if (isBengali) "ভেরিয়েন্টের নাম দিন" else "Variant name is required"
            }
            if (hasAnyData && vSell <= 0.0) {
                variantPriceErrors[idx] = if (isBengali) "সঠিক বিক্রি দাম দিন (> ০)" else "Valid selling price (> 0) required"
            }
            if (hasAnyData && vPackQtyRaw.isNotEmpty() && (vPackQty == null || vPackQty <= 0.0)) {
                variantPackQtyErrors[idx] = if (isBengali) "প্যাক পরিমাণ ০-এর বেশি হতে হবে" else "Pack qty must be > 0"
            }
            if (vCost < 0.0 || vMrp < 0.0) {
                variantCostMrpErrors[idx] = if (isBengali) "দাম ঋণাত্মক হতে পারে না" else "Cost or MRP cannot be negative"
            }
        }

        return MoreDetailsFieldErrors(
            secondaryUnitError = secondaryUnitError,
            secondaryRatioError = secondaryRatioError,
            secondaryPackPriceError = secondaryPackPriceError,
            secondaryBarcodeError = secondaryBarcodeError,
            wholesaleMinQtyError = wholesaleMinQtyError,
            wholesalePriceError = wholesalePriceError,
            boxUnitConflictError = boxUnitConflictError,
            piecesPerBoxError = piecesPerBoxError,
            boxPriceError = boxPriceError,
            boxMrpError = boxMrpError,
            bulkUnitError = bulkUnitError,
            bulkQtyError = bulkQtyError,
            bulkPriceError = bulkPriceError,
            bulkMrpError = bulkMrpError,
            bulkBarcodeError = bulkBarcodeError,
            extraBulkUnitErrors = extraBulkUnitErrors,
            extraBulkQtyErrors = extraBulkQtyErrors,
            extraBulkPriceErrors = extraBulkPriceErrors,
            extraBulkMrpErrors = extraBulkMrpErrors,
            extraBulkBarcodeErrors = extraBulkBarcodeConflicts,
            onlineMinOrderError = onlineMinOrderError,
            onlineMaxOrderError = onlineMaxOrderError,
            variantNameErrors = variantNameErrors,
            variantPriceErrors = variantPriceErrors,
            variantCostMrpErrors = variantCostMrpErrors,
            variantPackQtyErrors = variantPackQtyErrors,
            variantBarcodeErrors = variantBarcodeConflicts
        )
    }

    fun extractVariantBarcodes(variantsJson: String): List<String> {
        if (variantsJson.isBlank() || variantsJson == "[]") return emptyList()
        return VARIANT_BARCODE_REGEX.findAll(variantsJson)
            .map { it.groupValues[1].replace("\\\"", "\"").trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    fun findBarcodeConflicts(
        mainBarcode: String,
        variantBarcodes: List<String>,
        existingProducts: List<Product>,
        editingProductId: String?,
        isBengali: Boolean = false,
        primaryBulkBarcode: String = "",
        extraBulkBarcodes: List<String> = emptyList(),
        secondaryBarcode: String = ""
    ): BarcodeConflicts {
        val externalIndex = mutableMapOf<String, String>()
        for (prod in existingProducts) {
            if (editingProductId != null && prod.id == editingProductId) continue
            val displayName = prod.nameEn.ifBlank { prod.nameBn }.ifBlank { "Another product" }
            val primary = prod.barcode.trim()
            if (primary.isNotEmpty()) {
                externalIndex.putIfAbsent(primary.lowercase(Locale.ROOT), displayName)
            }
            for (vCode in extractVariantBarcodes(prod.barcodeVariantsJson)) {
                externalIndex.putIfAbsent(vCode.lowercase(Locale.ROOT), "$displayName (Variant)")
            }
        }

        val trimmedMain = mainBarcode.trim()
        val mainKey = trimmedMain.lowercase(Locale.ROOT)
        val trimmedVariants = variantBarcodes.map { it.trim() }
        val trimmedPrimaryBulk = primaryBulkBarcode.trim()
        val primaryBulkKey = trimmedPrimaryBulk.lowercase(Locale.ROOT)
        val trimmedExtraBulks = extraBulkBarcodes.map { it.trim() }
        val trimmedSecondary = secondaryBarcode.trim()
        val secondaryKey = trimmedSecondary.lowercase(Locale.ROOT)

        var mainConflict: String? = null
        if (mainKey.isNotEmpty()) {
            val externalMatch = externalIndex[mainKey]
            if (externalMatch != null) {
                mainConflict = if (isBengali) {
                    "এই বারকোডটি '$externalMatch'-এ ব্যবহৃত হচ্ছে"
                } else {
                    "Barcode already used by '$externalMatch'"
                }
            } else {
                val ownVarIdx = trimmedVariants.indexOfFirst { it.equals(trimmedMain, ignoreCase = true) }
                if (ownVarIdx >= 0) {
                    mainConflict = if (isBengali) {
                        "মূল বারকোড ভেরিয়েন্ট #${ownVarIdx + 1}-এর সাথে মিলে গেছে"
                    } else {
                        "Matches Variant #${ownVarIdx + 1} barcode"
                    }
                } else if (primaryBulkKey.isNotEmpty() && primaryBulkKey == mainKey) {
                    mainConflict = if (isBengali) {
                        "বাল্ক প্যাক বারকোডের সাথে মিলে গেছে"
                    } else {
                        "Matches Bulk Pack barcode"
                    }
                } else if (secondaryKey.isNotEmpty() && secondaryKey == mainKey) {
                    mainConflict = if (isBengali) {
                        "সেকেন্ডারি প্যাক বারকোডের সাথে মিলে গেছে"
                    } else {
                        "Matches Secondary Pack barcode"
                    }
                } else {
                    val ownBulkIdx = trimmedExtraBulks.indexOfFirst { it.equals(trimmedMain, ignoreCase = true) }
                    if (ownBulkIdx >= 0) {
                        mainConflict = if (isBengali) {
                            "বাল্ক প্যাক #${ownBulkIdx + 2}-এর সাথে মিলে গেছে"
                        } else {
                            "Matches Bulk Tier #${ownBulkIdx + 2} barcode"
                        }
                    }
                }
            }
        }

        val variantConflicts = mutableMapOf<Int, String>()
        trimmedVariants.forEachIndexed { idx, vCode ->
            if (vCode.isEmpty()) return@forEachIndexed
            val vKey = vCode.lowercase(Locale.ROOT)
            val externalMatch = externalIndex[vKey]
            if (externalMatch != null) {
                variantConflicts[idx] = if (isBengali) {
                    "'$externalMatch'-এর সাথে বারকোড মিলে গেছে"
                } else {
                    "Already used by '$externalMatch'"
                }
            } else if (mainKey.isNotEmpty() && vKey == mainKey) {
                variantConflicts[idx] = if (isBengali) {
                    "মূল পণ্যের বারকোডের সাথে মিলে গেছে"
                } else {
                    "Matches main product barcode"
                }
            } else if (primaryBulkKey.isNotEmpty() && vKey == primaryBulkKey) {
                variantConflicts[idx] = if (isBengali) {
                    "বাল্ক প্যাক বারকোডের সাথে মিলে গেছে"
                } else {
                    "Matches Bulk Pack barcode"
                }
            } else if (secondaryKey.isNotEmpty() && vKey == secondaryKey) {
                variantConflicts[idx] = if (isBengali) {
                    "সেকেন্ডারি প্যাক বারকোডের সাথে মিলে গেছে"
                } else {
                    "Matches Secondary Pack barcode"
                }
            } else {
                val dupVarIdx = trimmedVariants.indexOfFirstIndexed { otherIdx, otherCode ->
                    otherIdx != idx && otherCode.isNotEmpty() && otherCode.equals(vCode, ignoreCase = true)
                }
                val dupBulkIdx = trimmedExtraBulks.indexOfFirst { it.isNotEmpty() && it.equals(vCode, ignoreCase = true) }
                if (dupVarIdx >= 0) {
                    variantConflicts[idx] = if (isBengali) {
                        "ভেরিয়েন্ট #${dupVarIdx + 1}-এর সাথে মিলে গেছে"
                    } else {
                        "Duplicates Variant #${dupVarIdx + 1}"
                    }
                } else if (dupBulkIdx >= 0) {
                    variantConflicts[idx] = if (isBengali) {
                        "বাল্ক প্যাক #${dupBulkIdx + 2}-এর সাথে মিলে গেছে"
                    } else {
                        "Matches Bulk Tier #${dupBulkIdx + 2}"
                    }
                }
            }
        }

        var primaryBulkConflict: String? = null
        if (primaryBulkKey.isNotEmpty()) {
            val externalMatch = externalIndex[primaryBulkKey]
            primaryBulkConflict = when {
                externalMatch != null -> if (isBengali) "'$externalMatch'-এ ব্যবহৃত" else "Already used by '$externalMatch'"
                mainKey.isNotEmpty() && primaryBulkKey == mainKey -> if (isBengali) "মূল বারকোডের সাথে মিলে গেছে" else "Matches main product barcode"
                trimmedVariants.any { it.equals(trimmedPrimaryBulk, ignoreCase = true) } ->
                    if (isBengali) "একটি ভেরিয়েন্ট বারকোডের সাথে মিলে গেছে" else "Matches a variant barcode"
                secondaryKey.isNotEmpty() && primaryBulkKey == secondaryKey ->
                    if (isBengali) "সেকেন্ডারি প্যাক বারকোডের সাথে মিলে গেছে" else "Matches Secondary Pack barcode"
                trimmedExtraBulks.any { it.equals(trimmedPrimaryBulk, ignoreCase = true) } ->
                    if (isBengali) "অন্য বাল্ক প্যাকের সাথে মিলে গেছে" else "Duplicates another bulk tier"
                else -> null
            }
        }

        val extraBulkConflicts = mutableMapOf<Int, String>()
        trimmedExtraBulks.forEachIndexed { idx, bCode ->
            if (bCode.isEmpty()) return@forEachIndexed
            val bKey = bCode.lowercase(Locale.ROOT)
            val externalMatch = externalIndex[bKey]
            when {
                externalMatch != null -> extraBulkConflicts[idx] = if (isBengali) "'$externalMatch'-এ ব্যবহৃত" else "Already used by '$externalMatch'"
                mainKey.isNotEmpty() && bKey == mainKey -> extraBulkConflicts[idx] = if (isBengali) "মূল বারকোডের সাথে মিলে গেছে" else "Matches main product barcode"
                primaryBulkKey.isNotEmpty() && bKey == primaryBulkKey -> extraBulkConflicts[idx] = if (isBengali) "প্রথম বাল্ক প্যাকের সাথে মিলে গেছে" else "Duplicates Bulk Tier #1"
                secondaryKey.isNotEmpty() && bKey == secondaryKey -> extraBulkConflicts[idx] = if (isBengali) "সেকেন্ডারি প্যাক বারকোডের সাথে মিলে গেছে" else "Matches Secondary Pack barcode"
                trimmedVariants.any { it.equals(bCode, ignoreCase = true) } -> extraBulkConflicts[idx] = if (isBengali) "ভেরিয়েন্ট বারকোডের সাথে মিলে গেছে" else "Matches a variant barcode"
                else -> {
                    val dupOther = trimmedExtraBulks.indexOfFirstIndexed { otherIdx, otherCode ->
                        otherIdx != idx && otherCode.isNotEmpty() && otherCode.equals(bCode, ignoreCase = true)
                    }
                    if (dupOther >= 0) {
                        extraBulkConflicts[idx] = if (isBengali) "বাল্ক প্যাক #${dupOther + 2}-এর সাথে মিলে গেছে" else "Duplicates Bulk Tier #${dupOther + 2}"
                    }
                }
            }
        }

        var secondaryConflict: String? = null
        if (secondaryKey.isNotEmpty()) {
            val externalMatch = externalIndex[secondaryKey]
            secondaryConflict = when {
                externalMatch != null -> if (isBengali) "'$externalMatch'-এ ব্যবহৃত" else "Already used by '$externalMatch'"
                mainKey.isNotEmpty() && secondaryKey == mainKey -> if (isBengali) "মূল বারকোডের সাথে মিলে গেছে" else "Matches main product barcode"
                primaryBulkKey.isNotEmpty() && secondaryKey == primaryBulkKey -> if (isBengali) "বাল্ক প্যাক বারকোডের সাথে মিলে গেছে" else "Matches Bulk Pack barcode"
                trimmedVariants.any { it.equals(trimmedSecondary, ignoreCase = true) } ->
                    if (isBengali) "একটি ভেরিয়েন্ট বারকোডের সাথে মিলে গেছে" else "Matches a variant barcode"
                trimmedExtraBulks.any { it.equals(trimmedSecondary, ignoreCase = true) } ->
                    if (isBengali) "অন্য বাল্ক প্যাকের সাথে মিলে গেছে" else "Matches another bulk tier barcode"
                else -> null
            }
        }

        return BarcodeConflicts(
            mainConflictMessage = mainConflict,
            variantConflictMessages = variantConflicts,
            primaryBulkConflictMessage = primaryBulkConflict,
            extraBulkConflictMessages = extraBulkConflicts,
            secondaryConflictMessage = secondaryConflict
        )
    }

    private inline fun <T> List<T>.indexOfFirstIndexed(predicate: (Int, T) -> Boolean): Int {
        for (i in indices) {
            if (predicate(i, this[i])) return i
        }
        return -1
    }

    fun computeEan13CheckDigit(twelveDigits: String): Int {
        require(twelveDigits.length == 12 && twelveDigits.all { it.isDigit() }) {
            "EAN-13 base must be 12 numeric digits"
        }
        var sum = 0
        for (i in 0 until 12) {
            val digit = twelveDigits[i] - '0'
            sum += if (i % 2 == 0) digit else digit * 3
        }
        return (10 - (sum % 10)) % 10
    }

    fun generateUniqueBarcode(
        existingProducts: List<Product>,
        extraExcluded: Set<String> = emptySet(),
        random: Random = Random.Default
    ): String {
        val used = HashSet<String>(existingProducts.size * 2 + extraExcluded.size)
        for (p in existingProducts) {
            val b = p.barcode.trim()
            if (b.isNotEmpty()) used.add(b.lowercase(Locale.ROOT))
            for (v in extractVariantBarcodes(p.barcodeVariantsJson)) {
                used.add(v.lowercase(Locale.ROOT))
            }
        }
        for (ex in extraExcluded) {
            val trimmed = ex.trim()
            if (trimmed.isNotEmpty()) used.add(trimmed.lowercase(Locale.ROOT))
        }

        repeat(50) {
            val body = buildString(12) {
                append("890")
                repeat(9) { append(random.nextInt(0, 10)) }
            }
            val candidate = body + computeEan13CheckDigit(body).toString()
            if (!used.contains(candidate.lowercase(Locale.ROOT))) {
                return candidate
            }
        }
        val fallbackBody = "890" + (System.currentTimeMillis() % 1_000_000_000L).toString().padStart(9, '0')
        return fallbackBody + computeEan13CheckDigit(fallbackBody).toString()
    }

    fun addMonthsIso(months: Int, nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, months)
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }

    fun utcPickerMillisToIsoDate(utcMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(utcMillis)
    }

    fun expiryStringToUtcPickerMillis(rawDate: String): Long? {
        val parsed = ExpiryUtils.parseExpiry(rawDate) ?: return null
        val localCal = Calendar.getInstance().apply {
            timeInMillis = parsed.timestampMillis
        }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
            set(Calendar.MILLISECOND, 0)
        }
        return utcCal.timeInMillis
    }

    fun validateQuickAddFields(
        nameEn: String,
        nameBn: String,
        sellingPriceText: String,
        costPriceText: String,
        mrpText: String,
        currentStockText: String,
        lowStockThresholdText: String,
        expiryDateText: String,
        mainBarcodeConflict: String?,
        includeRequiredErrors: Boolean = true,
        isBengali: Boolean = false
    ): QuickAddFieldErrors {
        val nameErr = if (includeRequiredErrors && nameEn.isBlank() && nameBn.isBlank()) {
            if (isBengali) "পণ্যের নাম প্রদান করুন" else "Product name is required"
        } else null

        val sellTrimmed = sellingPriceText.trim()
        val parsedSell = sellTrimmed.toDoubleOrNull()
        val sellErr = when {
            sellTrimmed.isEmpty() -> if (includeRequiredErrors) {
                if (isBengali) "বিক্রি দাম প্রদান করুন (> ০)" else "Enter a valid selling price (> 0)"
            } else null
            parsedSell == null || parsedSell <= 0.0 -> {
                if (isBengali) "সঠিক বিক্রি দাম দিন (> ০)" else "Selling price must be > 0"
            }
            else -> null
        }

        fun checkNonNegative(raw: String, invalidMsg: String): String? {
            val t = raw.trim()
            if (t.isEmpty()) return null
            val v = t.toDoubleOrNull()
            return if (v == null || v < 0.0) invalidMsg else null
        }

        val mrpErr = checkNonNegative(
            mrpText,
            if (isBengali) "MRP ঋণাত্মক হতে পারে না" else "MRP cannot be negative"
        )
        val costErr = checkNonNegative(
            costPriceText,
            if (isBengali) "কেনা দাম ঋণাত্মক হতে পারে না" else "Cost cannot be negative"
        )
        val stockErr = checkNonNegative(
            currentStockText,
            if (isBengali) "স্টক ঋণাত্মক হতে পারে না" else "Stock cannot be negative"
        )
        val lowStockErr = checkNonNegative(
            lowStockThresholdText,
            if (isBengali) "সতর্কতা সীমা ঋণাত্মক হতে পারে না" else "Low alert limit cannot be negative"
        )

        val trimmedExpiry = expiryDateText.trim()
        val expiryErr = if (trimmedExpiry.isNotEmpty() && ExpiryUtils.parseExpiry(trimmedExpiry) == null) {
            if (isBengali) "সঠিক মেয়াদ তারিখ দিন (YYYY-MM-DD)" else "Invalid expiry date (use YYYY-MM-DD)"
        } else null

        return QuickAddFieldErrors(
            nameEnError = nameErr,
            sellingPriceError = sellErr,
            mrpError = mrpErr,
            costPriceError = costErr,
            currentStockError = stockErr,
            lowStockError = lowStockErr,
            barcodeError = mainBarcodeConflict,
            expiryDateError = expiryErr
        )
    }

    fun validateProductForm(
        nameEn: String,
        nameBn: String,
        sellingPriceText: String,
        costPriceText: String,
        mrpText: String,
        currentStockText: String,
        lowStockThresholdText: String,
        expiryDateText: String,
        secondaryUnitRatioText: String,
        wholesaleMinQtyText: String,
        wholesalePriceText: String,
        piecesPerBoxText: String,
        boxPriceText: String,
        boxMrpText: String,
        bulkQuantityText: String,
        bulkPriceText: String,
        isOnlineVisible: Boolean,
        onlineMinOrderQtyText: String,
        onlineMaxOrderQtyText: String,
        mainBarcode: String,
        variants: List<VariantInputSnapshot>,
        existingProducts: List<Product>,
        editingProductId: String?,
        isBengali: Boolean,
        unitType: String = "piece",
        secondaryUnitType: String = "",
        secondaryPackPriceText: String = "",
        bulkUnitType: String = "",
        bulkMrpText: String = "",
        bulkBarcodeText: String = "",
        extraBulkTiers: List<BulkTierInputSnapshot> = emptyList(),
        secondaryBarcodeText: String = ""
    ): ProductValidationResult {
        val conflicts = findBarcodeConflicts(
            mainBarcode = mainBarcode,
            variantBarcodes = variants.map { it.barcode },
            existingProducts = existingProducts,
            editingProductId = editingProductId,
            isBengali = isBengali,
            primaryBulkBarcode = bulkBarcodeText,
            extraBulkBarcodes = extraBulkTiers.map { it.barcode },
            secondaryBarcode = secondaryBarcodeText
        )

        val quickErrors = validateQuickAddFields(
            nameEn = nameEn,
            nameBn = nameBn,
            sellingPriceText = sellingPriceText,
            costPriceText = costPriceText,
            mrpText = mrpText,
            currentStockText = currentStockText,
            lowStockThresholdText = lowStockThresholdText,
            expiryDateText = expiryDateText,
            mainBarcodeConflict = conflicts.mainConflictMessage,
            includeRequiredErrors = true,
            isBengali = isBengali
        )

        val parsedSell = (sellingPriceText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        val parsedStock = (currentStockText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        val moreErrors = validateMoreDetailsFields(
            unitType = unitType,
            sellingPrice = parsedSell,
            currentStock = parsedStock,
            secondaryUnitType = secondaryUnitType,
            secondaryUnitRatioText = secondaryUnitRatioText,
            secondaryPackPriceText = secondaryPackPriceText,
            wholesaleMinQtyText = wholesaleMinQtyText,
            wholesalePriceText = wholesalePriceText,
            piecesPerBoxText = piecesPerBoxText,
            boxPriceText = boxPriceText,
            boxMrpText = boxMrpText,
            bulkUnitType = bulkUnitType,
            bulkQuantityText = bulkQuantityText,
            bulkPriceText = bulkPriceText,
            isOnlineVisible = isOnlineVisible,
            onlineMinOrderQtyText = onlineMinOrderQtyText,
            onlineMaxOrderQtyText = onlineMaxOrderQtyText,
            variants = variants,
            variantBarcodeConflicts = conflicts.variantConflictMessages,
            isBengali = isBengali,
            bulkMrpText = bulkMrpText,
            bulkBarcodeText = bulkBarcodeText,
            bulkBarcodeConflict = conflicts.primaryBulkConflictMessage,
            extraBulkTiers = extraBulkTiers,
            extraBulkBarcodeConflicts = conflicts.extraBulkConflictMessages,
            secondaryBarcodeText = secondaryBarcodeText,
            secondaryBarcodeConflict = conflicts.secondaryConflictMessage
        )

        if (quickErrors.hasAnyError) {
            return ProductValidationResult(
                isValid = false,
                errorMessage = quickErrors.firstErrorMessage,
                targetSection = FormSectionTarget.QUICK_ADD,
                moreDetailsErrors = moreErrors,
                quickAddErrors = quickErrors,
                firstErrorField = quickErrors.firstErrorField
            )
        }

        if (moreErrors.hasAnyError) {
            return ProductValidationResult(
                isValid = false,
                errorMessage = moreErrors.firstErrorMessage,
                targetSection = FormSectionTarget.MORE_DETAILS,
                moreDetailsErrors = moreErrors,
                quickAddErrors = quickErrors,
                firstErrorField = moreErrors.firstErrorField
            )
        }

        return ProductValidationResult(isValid = true)
    }
}
