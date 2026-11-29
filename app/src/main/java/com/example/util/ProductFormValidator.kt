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
    val isBulkRateHigherThanRetail: Boolean = false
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

data class MoreDetailsFieldErrors(
    val secondaryUnitError: String? = null,
    val secondaryRatioError: String? = null,
    val secondaryPackPriceError: String? = null,
    val wholesaleMinQtyError: String? = null,
    val wholesalePriceError: String? = null,
    val boxUnitConflictError: String? = null,
    val piecesPerBoxError: String? = null,
    val boxPriceError: String? = null,
    val boxMrpError: String? = null,
    val bulkUnitError: String? = null,
    val bulkQtyError: String? = null,
    val bulkPriceError: String? = null,
    val onlineMinOrderError: String? = null,
    val onlineMaxOrderError: String? = null,
    val variantNameErrors: Map<Int, String> = emptyMap(),
    val variantPriceErrors: Map<Int, String> = emptyMap(),
    val variantCostMrpErrors: Map<Int, String> = emptyMap(),
    val variantBarcodeErrors: Map<Int, String> = emptyMap()
) {
    val hasSecondaryError: Boolean
        get() = secondaryUnitError != null || secondaryRatioError != null || secondaryPackPriceError != null

    val hasWholesaleError: Boolean
        get() = wholesaleMinQtyError != null || wholesalePriceError != null

    val hasBoxError: Boolean
        get() = boxUnitConflictError != null || piecesPerBoxError != null || boxPriceError != null || boxMrpError != null

    val hasBulkError: Boolean
        get() = bulkUnitError != null || bulkQtyError != null || bulkPriceError != null

    val hasOnlineError: Boolean
        get() = onlineMinOrderError != null || onlineMaxOrderError != null

    val hasVariantsError: Boolean
        get() = variantNameErrors.isNotEmpty() ||
            variantPriceErrors.isNotEmpty() ||
            variantCostMrpErrors.isNotEmpty() ||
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
            ?: wholesaleMinQtyError
            ?: wholesalePriceError
            ?: boxUnitConflictError
            ?: piecesPerBoxError
            ?: boxPriceError
            ?: boxMrpError
            ?: bulkUnitError
            ?: bulkQtyError
            ?: bulkPriceError
            ?: onlineMinOrderError
            ?: onlineMaxOrderError
            ?: variantBarcodeErrors.entries.minByOrNull { it.key }?.value
            ?: variantNameErrors.entries.minByOrNull { it.key }?.value
            ?: variantPriceErrors.entries.minByOrNull { it.key }?.value
            ?: variantCostMrpErrors.entries.minByOrNull { it.key }?.value
}

data class BarcodeConflicts(
    val mainConflictMessage: String? = null,
    val variantConflictMessages: Map<Int, String> = emptyMap()
) {
    val hasAnyConflict: Boolean
        get() = mainConflictMessage != null || variantConflictMessages.isNotEmpty()
}

data class VariantInputSnapshot(
    val name: String,
    val barcode: String,
    val sellingPriceText: String,
    val costPriceText: String,
    val mrpText: String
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
    // Strictly disjoint across Secondary, Box ("box"), and Bulk
    val SECONDARY_UNIT_OPTIONS = listOf("packet", "strip", "pack", "pouch", "sachet", "dozen")
    val BULK_UNIT_OPTIONS = listOf("carton", "sack", "case", "bundle", "crate", "bale")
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
        val boxRate = if (piecesPerBox > 0 && boxPrice > 0.0) boxPrice / piecesPerBox else null
        val boxDiscount = if (boxRate != null && sellingPrice > 0.0 && boxRate < sellingPrice) {
            ((sellingPrice - boxRate) / sellingPrice) * 100.0
        } else null
        val isBoxHigher = boxRate != null && sellingPrice > 0.0 && boxRate > sellingPrice + 0.0001

        val bulkRate = if (bulkQuantity > 0.0 && bulkPrice > 0.0) bulkPrice / bulkQuantity else null
        val bulkDiscount = if (bulkRate != null && sellingPrice > 0.0 && bulkRate < sellingPrice) {
            ((sellingPrice - bulkRate) / sellingPrice) * 100.0
        } else null
        val isBulkHigher = bulkRate != null && sellingPrice > 0.0 && bulkRate > sellingPrice + 0.0001

        val wholesaleDiscount = if (wholesalePrice > 0.0 && sellingPrice > 0.0 && wholesalePrice < sellingPrice) {
            ((sellingPrice - wholesalePrice) / sellingPrice) * 100.0
        } else null

        val wholesaleProfit = if (wholesalePrice > 0.0 && costPrice > 0.0) {
            wholesalePrice - costPrice
        } else null

        val secondaryRate = if (secondaryUnitRatio > 0.0 && secondaryPackPrice > 0.0) {
            secondaryPackPrice / secondaryUnitRatio
        } else null
        val secondaryDiscount = if (secondaryRate != null && sellingPrice > 0.0 && secondaryRate < sellingPrice) {
            ((sellingPrice - secondaryRate) / sellingPrice) * 100.0
        } else null
        val isSecondaryHigher = secondaryRate != null && sellingPrice > 0.0 && secondaryRate > sellingPrice + 0.0001

        return TierRates(
            boxPerPieceRate = boxRate,
            boxDiscountVsRetailPercent = boxDiscount,
            bulkPerUnitRate = bulkRate,
            bulkDiscountVsRetailPercent = bulkDiscount,
            wholesaleDiscountVsRetailPercent = wholesaleDiscount,
            wholesaleProfitPerUnit = wholesaleProfit,
            secondaryPerUnitRate = secondaryRate,
            secondaryDiscountVsRetailPercent = secondaryDiscount,
            isSecondaryPackRateHigherThanRetail = isSecondaryHigher,
            isBoxRateHigherThanRetail = isBoxHigher,
            isBulkRateHigherThanRetail = isBulkHigher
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
        wholesaleMinQty: String,
        wholesalePrice: String,
        baseUnit: String,
        isBn: Boolean
    ): String {
        if (wholesaleMinQty.isBlank() && wholesalePrice.isBlank()) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val minQ = wholesaleMinQty.trim().toDoubleOrNull()
        val price = wholesalePrice.trim().toDoubleOrNull()
        val cleanBase = baseUnit.trim().ifBlank { "piece" }
        val basePlural = pluralizeUnit(cleanBase, minQ ?: 2.0)
        return when {
            price != null && price > 0.0 && minQ != null && minQ > 0.0 -> {
                if (isBn) "₹${formatCleanNumber(price)}/$cleanBase (${formatCleanNumber(minQ)}+ $basePlural)"
                else "₹${formatCleanNumber(price)}/$cleanBase for ${formatCleanNumber(minQ)}+ $basePlural"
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
        isBn: Boolean
    ): String {
        if (bulkUnitType.isBlank() && bulkQuantity.isBlank() && bulkPrice.isBlank()) {
            return if (isBn) "সেট করা নেই" else "Not configured"
        }
        val unit = bulkUnitType.trim().ifBlank { if (isBn) "বাল্ক" else "bulk" }
        val qty = bulkQuantity.trim().toDoubleOrNull()
        val price = bulkPrice.trim().toDoubleOrNull()
        val basePlural = pluralizeUnit(baseUnit, qty ?: 2.0)
        return when {
            qty != null && qty > 0.0 && price != null && price > 0.0 -> {
                "$unit = ${formatCleanNumber(qty)} $basePlural, ₹${formatCleanNumber(price)}"
            }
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
        isBengali: Boolean = false
    ): MoreDetailsFieldErrors {
        val primaryNorm = unitType.trim().lowercase(Locale.ROOT)
        val secondaryNorm = secondaryUnitType.trim().lowercase(Locale.ROOT)
        val bulkNorm = bulkUnitType.trim().lowercase(Locale.ROOT)

        val secondaryUsed = secondaryUnitType.isNotBlank() ||
            secondaryUnitRatioText.isNotBlank() ||
            secondaryPackPriceText.isNotBlank()
        val wholesaleUsed = wholesaleMinQtyText.isNotBlank() || wholesalePriceText.isNotBlank()
        val boxUsed = piecesPerBoxText.isNotBlank() || boxPriceText.isNotBlank() || boxMrpText.isNotBlank()
        val bulkUsed = bulkUnitType.isNotBlank() || bulkQuantityText.isNotBlank() || bulkPriceText.isNotBlank()

        var secondaryUnitError: String? = null
        var secondaryRatioError: String? = null
        var secondaryPackPriceError: String? = null
        var wholesaleMinQtyError: String? = null
        var wholesalePriceError: String? = null
        var boxUnitConflictError: String? = null
        var piecesPerBoxError: String? = null
        var boxPriceError: String? = null
        var boxMrpError: String? = null
        var bulkUnitError: String? = null
        var bulkQtyError: String? = null
        var bulkPriceError: String? = null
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
                if (parsedRatio == null || parsedRatio < 2.0) {
                    secondaryRatioError = if (isBengali) "কমপক্ষে ২ হতে হবে" else "Must be at least 2"
                }
            }

            if (secondaryPackPriceText.isNotBlank()) {
                val parsedPackPrice = secondaryPackPriceText.trim().toDoubleOrNull()
                if (parsedPackPrice == null || parsedPackPrice <= 0.0) {
                    secondaryPackPriceError = if (isBengali) "সঠিক প্যাক দাম দিন (> ০)" else "Pack price must be > 0"
                }
            }
        }

        // 2. Wholesale Pricing Tier validation
        if (wholesaleUsed) {
            if (wholesaleMinQtyText.isBlank()) {
                wholesaleMinQtyError = if (isBengali) "ন্যূনতম পরিমাণ দিন" else "Min Qty is required"
            } else {
                val parsedMinQty = wholesaleMinQtyText.trim().toDoubleOrNull()
                if (parsedMinQty == null || parsedMinQty < 2.0) {
                    wholesaleMinQtyError = if (isBengali) "ন্যূনতম পরিমাণ কমপক্ষে ২ হতে হবে" else "Min Qty must be at least 2"
                }
            }

            if (wholesalePriceText.isBlank()) {
                wholesalePriceError = if (isBengali) "পাইকারি দাম দিন" else "Wholesale price is required"
            } else {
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

            if (boxMrpText.isNotBlank()) {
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

        // 4. Bulk Packaging Tier validation
        if (bulkUsed) {
            if (bulkUnitType.isBlank()) {
                bulkUnitError = if (isBengali) "বাল্ক এককের নাম দিন" else "Bulk unit is required"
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
                bulkQtyError = if (isBengali) "বাল্ক পরিমাণ দিন" else "Bulk Qty is required"
            } else {
                val parsedBulkQty = bulkQuantityText.trim().toDoubleOrNull()
                if (parsedBulkQty == null || parsedBulkQty < 2.0) {
                    bulkQtyError = if (isBengali) "বাল্ক পরিমাণ কমপক্ষে ২ হতে হবে" else "Bulk Qty must be at least 2"
                }
            }

            if (bulkPriceText.isBlank()) {
                bulkPriceError = if (isBengali) "বাল্ক দাম দিন" else "Bulk Price is required"
            } else {
                val parsedBulkPrice = bulkPriceText.trim().toDoubleOrNull()
                if (parsedBulkPrice == null || parsedBulkPrice <= 0.0) {
                    bulkPriceError = if (isBengali) "সঠিক বাল্ক দাম দিন (> ০)" else "Bulk Price must be > 0"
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

        variants.forEachIndexed { idx, v ->
            val vSell = v.sellingPriceText.trim().toDoubleOrNull() ?: 0.0
            val vCost = v.costPriceText.trim().toDoubleOrNull() ?: 0.0
            val vMrp = v.mrpText.trim().toDoubleOrNull() ?: 0.0
            val hasAnyData = v.name.isNotBlank() || v.barcode.isNotBlank() || vSell > 0.0 || vCost > 0.0 || vMrp > 0.0
            if (hasAnyData && v.name.isBlank()) {
                variantNameErrors[idx] = if (isBengali) "ভেরিয়েন্টের নাম দিন" else "Variant name is required"
            }
            if (hasAnyData && vSell <= 0.0) {
                variantPriceErrors[idx] = if (isBengali) "সঠিক বিক্রি দাম দিন (> ০)" else "Valid selling price (> 0) required"
            }
            if (vCost < 0.0 || vMrp < 0.0) {
                variantCostMrpErrors[idx] = if (isBengali) "দাম ঋণাত্মক হতে পারে না" else "Cost or MRP cannot be negative"
            }
        }

        return MoreDetailsFieldErrors(
            secondaryUnitError = secondaryUnitError,
            secondaryRatioError = secondaryRatioError,
            secondaryPackPriceError = secondaryPackPriceError,
            wholesaleMinQtyError = wholesaleMinQtyError,
            wholesalePriceError = wholesalePriceError,
            boxUnitConflictError = boxUnitConflictError,
            piecesPerBoxError = piecesPerBoxError,
            boxPriceError = boxPriceError,
            boxMrpError = boxMrpError,
            bulkUnitError = bulkUnitError,
            bulkQtyError = bulkQtyError,
            bulkPriceError = bulkPriceError,
            onlineMinOrderError = onlineMinOrderError,
            onlineMaxOrderError = onlineMaxOrderError,
            variantNameErrors = variantNameErrors,
            variantPriceErrors = variantPriceErrors,
            variantCostMrpErrors = variantCostMrpErrors,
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
        isBengali: Boolean = false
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
            } else {
                val dupIdx = trimmedVariants.indexOfFirstIndexed { otherIdx, otherCode ->
                    otherIdx != idx && otherCode.isNotEmpty() && otherCode.equals(vCode, ignoreCase = true)
                }
                if (dupIdx >= 0) {
                    variantConflicts[idx] = if (isBengali) {
                        "ভেরিয়েন্ট #${dupIdx + 1}-এর সাথে মিলে গেছে"
                    } else {
                        "Duplicates Variant #${dupIdx + 1}"
                    }
                }
            }
        }

        return BarcodeConflicts(
            mainConflictMessage = mainConflict,
            variantConflictMessages = variantConflicts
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
        bulkUnitType: String = ""
    ): ProductValidationResult {
        val conflicts = findBarcodeConflicts(
            mainBarcode = mainBarcode,
            variantBarcodes = variants.map { it.barcode },
            existingProducts = existingProducts,
            editingProductId = editingProductId,
            isBengali = isBengali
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
            isBengali = isBengali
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
