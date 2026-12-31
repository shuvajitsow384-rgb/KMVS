package com.example.util

import com.example.data.model.Product
import com.example.data.model.PurchaseItem
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

data class ProductPriceUpdate(
    val newMrp: Double? = null,
    val newSellingPrice: Double? = null,
    val expiryDate: String = "",
    val mfgDate: String = ""
)

data class PurchaseBillLineDraft(
    val purchaseItem: PurchaseItem,
    val unitType: String,
    val newMrp: Double,
    val newSellingPrice: Double,
    val mfgDate: String = "",
    val unitCostInput: String = ""
)

enum class MarginHealth {
    NEUTRAL,
    HEALTHY,
    LOW,
    NEGATIVE,
    ABOVE_MRP
}

data class MarginPreview(
    val profitPerUnit: Double,
    val marginPercent: Double,
    val health: MarginHealth
)

data class PurchaseBillTotals(
    val goodsSubtotal: Double,
    val deliveryCharges: Double,
    val todayBillTotal: Double,
    val prevCreditDue: Double,
    val totalPayableOutstanding: Double,
    val paidNowAmount: Double,
    val remainingSupplierDue: Double,
    val billDueAmount: Double
)

data class SupplierPurchaseBillDraftState(
    val isActive: Boolean = false,
    val billId: String = java.util.UUID.randomUUID().toString(),
    val selectedSupplierId: String? = null,
    val selectedSupplierFallback: com.example.data.model.Supplier? = null,
    val billLines: List<PurchaseBillLineDraft> = emptyList(),
    val productSearchQuery: String = "",
    val selectedProductId: String? = null,
    val selectedProductFallback: Product? = null,
    val isSearchOpen: Boolean = false,
    val itemQtyInput: String = "1",
    val itemCostInput: String = "",
    val itemMrpInput: String = "",
    val itemSellingPriceInput: String = "",
    val expiryInputText: String = "",
    val batchNumberInput: String = "",
    val mfgDateInput: String = "",
    val editingIndex: Int? = null,
    val billPhotos: List<String> = emptyList(),
    val deliveryChargesInput: String = "0",
    val paidNowInput: String = "0",
    val paidVia: String = SupplierPaymentModeHelper.MODE_CASH,
    val splitCashInput: String = "",
    val invoiceNoInput: String = "",
    val billDateMillis: Long = System.currentTimeMillis(),
    val pendingNewProductDraft: Product? = null,
    val isEditMode: Boolean = false,
    val editingOriginalSupplierId: String? = null,
    val editingOriginalBillNetDue: Double = 0.0,
    val editingOriginalCashPocket: String = "",
    val editingOriginalCashPocketFromLedger: String = "",
    val editingOriginalDrawerAddBack: Double = 0.0,
    val editingOriginalReserveAddBack: Double = 0.0
) {
    fun hasUnsavedChanges(): Boolean {
        if (isEditMode) return false
        if (billLines.isNotEmpty()) return true
        if (billPhotos.isNotEmpty()) return true
        if (selectedProductId != null || selectedProductFallback != null) return true
        if (productSearchQuery.isNotBlank()) return true
        if ((PurchaseBillHelper.parseDecimalOrZero(itemCostInput)) > 0.0) return true
        if ((PurchaseBillHelper.parseDecimalOrZero(itemMrpInput)) > 0.0) return true
        if ((PurchaseBillHelper.parseDecimalOrZero(itemSellingPriceInput)) > 0.0) return true
        val trimmedQty = itemQtyInput.trim()
        if (trimmedQty.isNotEmpty() && trimmedQty != "1") return true
        if (expiryInputText.isNotBlank() || batchNumberInput.isNotBlank() || mfgDateInput.isNotBlank()) return true
        if (PurchaseBillHelper.parseDecimalOrZero(deliveryChargesInput) > 0.0) return true
        if (PurchaseBillHelper.parseDecimalOrZero(paidNowInput) > 0.0) return true
        if (invoiceNoInput.isNotBlank()) return true
        return false
    }
}

object PurchaseBillHelper {

    const val MAX_INTEGER_DIGITS = 7
    const val MAX_PAID_INTEGER_DIGITS = 9
    const val MAX_COST_DECIMALS = 9
    const val MAX_PRICE_DECIMALS = 2
    const val MAX_QTY_DECIMALS_DECIMAL_UNIT = 3
    const val MAX_QTY_DECIMALS_WHOLE_UNIT = 0

    fun allowsDecimalQuantity(unitType: String?): Boolean {
        val clean = unitType?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return StockOutAccountingHelper.allowsDecimalQuantity(clean)
    }

    fun sanitizeDecimalInput(
        raw: String,
        maxDecimals: Int = MAX_PRICE_DECIMALS,
        maxIntegerDigits: Int = MAX_INTEGER_DIGITS
    ): String {
        val safeMaxInt = maxIntegerDigits.coerceAtLeast(1)
        val safeMaxDec = maxDecimals.coerceAtLeast(0)
        if (safeMaxDec == 0) {
            return raw.filter { it.isDigit() }.take(safeMaxInt)
        }
        val cleaned = raw.filter { it.isDigit() || it == '.' }
        val dotIdx = cleaned.indexOf('.')
        if (dotIdx < 0) return cleaned.take(safeMaxInt)
        val integerPart = cleaned.substring(0, dotIdx).take(safeMaxInt)
        val fractionalPart = cleaned.substring(dotIdx + 1).replace(".", "").take(safeMaxDec)
        return "$integerPart.$fractionalPart"
    }

    fun sanitizeCostInput(
        raw: String,
        maxIntegerDigits: Int = MAX_INTEGER_DIGITS,
        maxDecimals: Int = MAX_COST_DECIMALS
    ): String {
        return sanitizeDecimalInput(
            raw = raw,
            maxDecimals = maxDecimals,
            maxIntegerDigits = maxIntegerDigits
        )
    }

    fun sanitizeQuantityInput(
        raw: String,
        unitType: String?,
        maxIntegerDigits: Int = MAX_INTEGER_DIGITS
    ): String {
        val maxDec = if (allowsDecimalQuantity(unitType)) {
            MAX_QTY_DECIMALS_DECIMAL_UNIT
        } else {
            MAX_QTY_DECIMALS_WHOLE_UNIT
        }
        return sanitizeDecimalInput(
            raw = raw,
            maxDecimals = maxDec,
            maxIntegerDigits = maxIntegerDigits
        )
    }

    fun parseBigDecimalOrNull(raw: String): BigDecimal? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == ".") return null
        val normalized = when {
            trimmed.startsWith(".") -> "0$trimmed"
            trimmed.endsWith(".") -> "${trimmed}0"
            else -> trimmed
        }
        return try {
            val bd = BigDecimal(normalized)
            if (bd >= BigDecimal.ZERO) bd else null
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun parseBigDecimalOrZero(raw: String): BigDecimal {
        return parseBigDecimalOrNull(raw) ?: BigDecimal.ZERO
    }

    fun parseDecimalOrNull(raw: String): Double? {
        return parseBigDecimalOrNull(raw)?.toDouble()?.takeIf { it.isFinite() && it >= 0.0 }
    }

    fun parseDecimalOrZero(raw: String): Double {
        return parseDecimalOrNull(raw) ?: 0.0
    }

    fun roundCurrency(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun formatCurrency(value: Double): String {
        val safe = roundCurrency(value)
        return String.format(Locale.US, "%.2f", safe)
    }

    fun formatInputNumber(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return ""
        val bd = BigDecimal.valueOf(value)
            .setScale(MAX_PRICE_DECIMALS, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0" || plain == "0") "" else plain
    }

    fun formatCostNumber(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return ""
        val bd = BigDecimal.valueOf(value)
            .setScale(MAX_COST_DECIMALS, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0" || plain == "0") "" else plain
    }

    fun formatQtyInput(value: Double, unitType: String?): String {
        if (!value.isFinite() || value <= 0.0) return ""
        val scale = if (allowsDecimalQuantity(unitType)) MAX_QTY_DECIMALS_DECIMAL_UNIT else 0
        val bd = BigDecimal.valueOf(value)
            .setScale(scale, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0" || plain == "0") "" else plain
    }

    fun computeLineSubtotal(quantity: Double, unitCost: Double): Double {
        val safeQty = if (quantity.isFinite() && quantity > 0.0) quantity else 0.0
        val safeCost = if (unitCost.isFinite() && unitCost > 0.0) unitCost else 0.0
        return BigDecimal.valueOf(safeQty)
            .multiply(BigDecimal.valueOf(safeCost))
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun computeLineSubtotal(
        quantityInput: String,
        unitCostInput: String,
        fallbackCost: Double = 0.0
    ): Double {
        val qtyBd = parseBigDecimalOrZero(quantityInput)
        val costBd = parseBigDecimalOrNull(unitCostInput)
            ?: BigDecimal.valueOf(if (fallbackCost.isFinite() && fallbackCost > 0.0) fallbackCost else 0.0)
        return qtyBd
            .multiply(costBd)
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun computeBillTotals(
        lines: List<PurchaseBillLineDraft>,
        deliveryCharges: Double,
        prevCreditDue: Double,
        paidNowAmount: Double
    ): PurchaseBillTotals {
        var subtotalBd = BigDecimal.ZERO
        for (line in lines) {
            val lineSub = line.purchaseItem.subtotal.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
            subtotalBd = subtotalBd.add(BigDecimal.valueOf(lineSub))
        }
        val safeSubtotal = subtotalBd.setScale(2, RoundingMode.HALF_UP)
        val safeDelivery = BigDecimal.valueOf(
            if (deliveryCharges.isFinite() && deliveryCharges > 0.0) deliveryCharges else 0.0
        ).setScale(2, RoundingMode.HALF_UP)
        val todayTotal = safeSubtotal.add(safeDelivery).setScale(2, RoundingMode.HALF_UP)
        val safePrev = BigDecimal.valueOf(
            if (prevCreditDue.isFinite()) prevCreditDue else 0.0
        ).setScale(2, RoundingMode.HALF_UP)
        val totalPayable = todayTotal.add(safePrev).setScale(2, RoundingMode.HALF_UP)
        val safePaid = BigDecimal.valueOf(
            if (paidNowAmount.isFinite() && paidNowAmount > 0.0) paidNowAmount else 0.0
        ).setScale(2, RoundingMode.HALF_UP)
        val remaining = totalPayable.subtract(safePaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        val billDue = todayTotal.subtract(safePaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

        return PurchaseBillTotals(
            goodsSubtotal = safeSubtotal.toDouble(),
            deliveryCharges = safeDelivery.toDouble(),
            todayBillTotal = todayTotal.toDouble(),
            prevCreditDue = safePrev.toDouble(),
            totalPayableOutstanding = totalPayable.toDouble(),
            paidNowAmount = safePaid.toDouble(),
            remainingSupplierDue = remaining.toDouble(),
            billDueAmount = billDue.toDouble()
        )
    }

    fun applySelectedProductToDraft(
        draft: SupplierPurchaseBillDraftState,
        product: Product,
        initialQtyOverride: Double? = null
    ): SupplierPurchaseBillDraftState {
        val qtyStr = if (initialQtyOverride != null && initialQtyOverride > 0.0) {
            ProductFormValidator.formatCleanNumber(initialQtyOverride).ifBlank { "1" }
        } else {
            "1"
        }
        return draft.copy(
            selectedProductId = product.id,
            selectedProductFallback = product,
            productSearchQuery = product.nameEn.ifBlank { product.nameBn },
            isSearchOpen = false,
            itemQtyInput = qtyStr,
            itemCostInput = formatCostNumber(product.costPrice),
            itemMrpInput = formatInputNumber(product.mrp),
            itemSellingPriceInput = formatInputNumber(product.sellingPrice),
            expiryInputText = ExpiryDetailHelper.normalizeToIso(product.expiryDate) ?: product.expiryDate,
            batchNumberInput = "",
            mfgDateInput = ""
        )
    }

    fun applyCreatedProductToDraft(
        draft: SupplierPurchaseBillDraftState,
        createdProduct: Product
    ): SupplierPurchaseBillDraftState {
        return applySelectedProductToDraft(
            draft = draft.copy(
                pendingNewProductDraft = null,
                editingIndex = null
            ),
            product = createdProduct
        )
    }

    fun resetItemEntryInDraft(
        draft: SupplierPurchaseBillDraftState
    ): SupplierPurchaseBillDraftState {
        return draft.copy(
            selectedProductId = null,
            selectedProductFallback = null,
            productSearchQuery = "",
            itemQtyInput = "1",
            itemCostInput = "",
            itemMrpInput = "",
            itemSellingPriceInput = "",
            expiryInputText = "",
            batchNumberInput = "",
            mfgDateInput = "",
            editingIndex = null
        )
    }

    fun computeExpiryOffsetIso(months: Int): String {
        return ProductFormValidator.addMonthsIso(months)
    }

    fun computeMarginPreview(cost: Double, mrp: Double, sellingPrice: Double): MarginPreview {
        val safeSell = if (sellingPrice.isFinite() && sellingPrice > 0.0) sellingPrice else 0.0
        val safeCost = if (cost.isFinite() && cost > 0.0) cost else 0.0
        val safeMrp = if (mrp.isFinite() && mrp > 0.0) mrp else 0.0
        if (safeSell <= 0.0) {
            return MarginPreview(0.0, 0.0, MarginHealth.NEUTRAL)
        }
        val sellBd = BigDecimal.valueOf(safeSell)
        val costBd = BigDecimal.valueOf(safeCost)
        val rawProfitBd = sellBd.subtract(costBd)
        val profitBd = rawProfitBd.setScale(2, RoundingMode.HALF_UP)
        val profit = profitBd.toDouble()
        val marginPct = if (sellBd.compareTo(BigDecimal.ZERO) > 0) {
            rawProfitBd
                .multiply(BigDecimal.valueOf(100))
                .divide(sellBd, 2, RoundingMode.HALF_UP)
                .toDouble()
        } else 0.0
        val health = when {
            safeMrp > 0.0 && safeSell > safeMrp -> MarginHealth.ABOVE_MRP
            rawProfitBd.compareTo(BigDecimal.ZERO) < 0 -> MarginHealth.NEGATIVE
            marginPct < 5.0 -> MarginHealth.LOW
            else -> MarginHealth.HEALTHY
        }
        return MarginPreview(
            profitPerUnit = profit,
            marginPercent = marginPct,
            health = health
        )
    }

    fun filterCatalogProducts(
        products: List<Product>,
        query: String,
        limit: Int = 40
    ): List<Product> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return products
                .sortedBy { it.nameEn.ifBlank { it.nameBn }.lowercase(Locale.ROOT) }
                .take(limit)
        }

        val lowerQuery = trimmed.lowercase(Locale.ROOT)
        val tokens = lowerQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

        val scored = products.mapNotNull { product ->
            val nameEn = product.nameEn.lowercase(Locale.ROOT)
            val nameBn = product.nameBn.lowercase(Locale.ROOT)
            val category = product.category.lowercase(Locale.ROOT)
            val primaryBarcode = product.barcode.lowercase(Locale.ROOT)
            val variantBarcodes = ProductFormValidator.extractVariantBarcodes(product.barcodeVariantsJson)
                .map { it.lowercase(Locale.ROOT) }

            val exactBarcode = primaryBarcode == lowerQuery || variantBarcodes.any { it == lowerQuery }
            if (exactBarcode) {
                return@mapNotNull product to 0
            }

            val allTokensMatch = tokens.all { token ->
                nameEn.contains(token) ||
                    nameBn.contains(token) ||
                    category.contains(token) ||
                    primaryBarcode.contains(token) ||
                    variantBarcodes.any { it.contains(token) }
            }
            if (!allTokensMatch) return@mapNotNull null

            val score = when {
                nameEn.startsWith(lowerQuery) || nameBn.startsWith(lowerQuery) -> 1
                primaryBarcode.startsWith(lowerQuery) || variantBarcodes.any { it.startsWith(lowerQuery) } -> 2
                nameEn.contains(lowerQuery) || nameBn.contains(lowerQuery) -> 3
                else -> 4
            }
            product to score
        }

        return scored
            .sortedWith(
                compareBy<Pair<Product, Int>> { it.second }
                    .thenBy { it.first.nameEn.ifBlank { it.first.nameBn }.lowercase(Locale.ROOT) }
            )
            .map { it.first }
            .take(limit)
    }

    fun buildEditDraftState(
        purchase: com.example.data.model.Purchase,
        items: List<PurchaseItem>,
        products: List<Product>,
        suppliers: List<com.example.data.model.Supplier>,
        batches: List<com.example.data.model.ProductBatch> = emptyList(),
        cashLedgerEntries: List<com.example.data.model.CashLedgerEntry> = emptyList(),
        activeShiftId: String = "",
        isLegacyBillInCurrentShift: Boolean = true
    ): SupplierPurchaseBillDraftState {
        val productsById = products.associateBy { it.id }
        val batchesById = batches.associateBy { it.id }

        val matchedSupplier = suppliers.find { it.id == purchase.supplierId }
            ?: suppliers.find { it.name.equals(purchase.supplierName.trim(), ignoreCase = true) }

        val lineDrafts = items.map { item ->
            val prod = productsById[item.productId]
            val batch = batchesById["batch_${purchase.id}_${item.id}"]
            val unitType = prod?.unitType.orEmpty().ifBlank { "pcs" }
            val resolvedCost = item.unitCost.takeIf { it > 0.0 } ?: (prod?.costPrice ?: 0.0)
            PurchaseBillLineDraft(
                purchaseItem = item.copy(purchaseId = purchase.id),
                unitType = unitType,
                newMrp = prod?.mrp ?: 0.0,
                newSellingPrice = batch?.sellingPrice?.takeIf { it > 0.0 } ?: (prod?.sellingPrice ?: 0.0),
                mfgDate = batch?.mfgDate.orEmpty(),
                unitCostInput = formatCostNumber(resolvedCost)
            )
        }

        val goodsSubtotal = lineDrafts.sumOf { it.purchaseItem.subtotal }
        val deliveryDiff = roundCurrency((purchase.totalAmount - goodsSubtotal).coerceAtLeast(0.0))

        val rawPaidMode = purchase.paidVia.ifBlank { purchase.paymentMode }
        val splitParsed = SupplierPaymentModeHelper.parseSplitAmounts(rawPaidMode, purchase.amountPaid)
        val resolvedPaidVia = when {
            splitParsed != null || SupplierPaymentModeHelper.isSplitText(rawPaidMode) -> SupplierPaymentModeHelper.MODE_SPLIT
            purchase.amountPaid <= 0.005 -> SupplierPaymentModeHelper.MODE_CASH
            else -> SupplierPaymentModeHelper.normalizeCanonicalMode(rawPaidMode)
                .takeUnless { it == SupplierPaymentModeHelper.MODE_CREDIT }
                ?: SupplierPaymentModeHelper.MODE_CASH
        }
        val splitCashInput = splitParsed?.let { SupplierPaymentModeHelper.formatCompactRupees(it.first) }.orEmpty()

        val billNetDueImpact = roundCurrency(purchase.totalAmount - purchase.amountPaid)
        val editCashContext = CashPocketEngine.resolvePurchaseEditCashContext(
            purchase = purchase,
            cashLedgerEntries = cashLedgerEntries,
            activeShiftId = activeShiftId,
            isLegacyBillInCurrentShift = isLegacyBillInCurrentShift
        )

        return SupplierPurchaseBillDraftState(
            isActive = true,
            billId = purchase.id,
            selectedSupplierId = matchedSupplier?.id ?: purchase.supplierId.takeIf { it.isNotBlank() },
            selectedSupplierFallback = matchedSupplier ?: purchase.supplierName.takeIf { it.isNotBlank() }?.let { supName ->
                com.example.data.model.Supplier(
                    id = purchase.supplierId,
                    name = supName,
                    balance = purchase.previousBalance
                )
            },
            billLines = lineDrafts,
            billPhotos = BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson),
            deliveryChargesInput = if (deliveryDiff > 0.005) formatInputNumber(deliveryDiff) else "0",
            paidNowInput = if (purchase.amountPaid > 0.005) formatInputNumber(purchase.amountPaid) else "0",
            paidVia = resolvedPaidVia,
            splitCashInput = splitCashInput,
            invoiceNoInput = purchase.notes,
            billDateMillis = purchase.datetime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            isEditMode = true,
            editingOriginalSupplierId = matchedSupplier?.id ?: purchase.supplierId.takeIf { it.isNotBlank() },
            editingOriginalBillNetDue = billNetDueImpact,
            editingOriginalCashPocket = purchase.cashPocket,
            editingOriginalCashPocketFromLedger = editCashContext.ledgerPocket?.key.orEmpty(),
            editingOriginalDrawerAddBack = editCashContext.drawerAddBack,
            editingOriginalReserveAddBack = editCashContext.reserveAddBack
        )
    }
}
