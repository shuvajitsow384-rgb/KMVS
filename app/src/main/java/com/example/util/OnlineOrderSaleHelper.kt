package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.util.Locale
import kotlin.math.abs

data class OnlineOrderItemReview(
    val item: OnlineOrderItem,
    val product: Product?,
    val currentCatalogUnitPrice: Double?,
    val expectedSubtotal: Double?,
    val requestedBaseQty: Double,
    val availableBaseStock: Double,
    val isMissingProduct: Boolean,
    val isHiddenOnline: Boolean,
    val isPriceChanged: Boolean,
    val isOutOfStock: Boolean
) {
    val hasIssue: Boolean
        get() = isMissingProduct || isHiddenOnline || isPriceChanged || isOutOfStock
}

data class OnlineOrderReview(
    val orderId: String,
    val items: List<OnlineOrderItemReview>,
    val hasPriceChanged: Boolean,
    val hasOutOfStock: Boolean,
    val hasUnavailableProduct: Boolean,
    val orderedTotal: Double,
    val expectedCatalogTotal: Double
) {
    val hasAnyWarning: Boolean
        get() = hasPriceChanged || hasOutOfStock || hasUnavailableProduct

    val warningBadgeText: String
        get() = OnlineOrderSaleHelper.WARNING_BADGE_LABEL
}

data class OnlineOrderCompletionPlan(
    val order: OnlineOrder,
    val sale: Sale,
    val saleItems: List<SaleItem>,
    val originalProducts: List<Product>,
    val updatedProducts: List<Product>,
    val originalCustomer: Customer?,
    val updatedCustomer: Customer?,
    val ledgerEntry: LedgerEntry?,
    val orderPaymentStatus: String,
    val orderPaymentMode: String,
    val orderRefId: String,
    val shouldIncrementCompletedOrderCount: Boolean,
    val totalCost: Double,
    val grossProfit: Double,
    val completedAtMs: Long
)

/**
 * Pure domain logic for:
 * - Price & stock verification on pending online orders (never auto-rejects)
 * - Converting an online order into a real POS Sale, stock deductions, profit calculation,
 *   and Credit Khata ledger entry with deterministic idempotent IDs
 * - Formatting and extracting "Online order #X" labels for bills and receipts
 */
object OnlineOrderSaleHelper {

    const val WARNING_BADGE_LABEL = "Price changed / Out of stock"
    const val ONLINE_SALE_ID_PREFIX = "online_sale_"
    const val ONLINE_LEDGER_ID_PREFIX = "online_ledger_"
    const val ONLINE_STORE_STAFF_ID = "online_store"

    private const val PRICE_TOLERANCE = 0.015
    private const val TOTAL_TOLERANCE = 0.05
    private const val STOCK_EPSILON = 1e-6

    private val ONLINE_ORDER_LABEL_REGEX = Regex(
        pattern = """Online order\s+#[^\s|,;()]+""",
        option = RegexOption.IGNORE_CASE
    )

    fun deterministicSaleId(orderId: String): String =
        "$ONLINE_SALE_ID_PREFIX${orderId.trim()}"

    fun deterministicLedgerId(orderId: String): String =
        "$ONLINE_LEDGER_ID_PREFIX${orderId.trim()}"

    fun deterministicSaleItemId(saleId: String, index: Int): String =
        "${saleId}_item_$index"

    fun formatOnlineOrderLabel(orderNumberOrId: String): String {
        val clean = orderNumberOrId.trim().removePrefix("#")
        return "Online order #$clean"
    }

    /**
     * Extracts `"Online order #X"` from [sale.notes] if present; returns null for regular POS bills
     * so normal POS receipts and bills remain completely unchanged.
     */
    fun extractOnlineOrderLabel(sale: Sale): String? {
        val notes = sale.notes.trim()
        if (notes.isEmpty()) return null
        val match = ONLINE_ORDER_LABEL_REGEX.find(notes) ?: return null
        val numberPart = match.value.substringAfter('#').trim()
        if (numberPart.isBlank()) return null
        return "Online order #$numberPart"
    }

    fun isCancelledOrRejectedStatus(status: String): Boolean {
        val normalized = status.trim().uppercase(Locale.ROOT)
        return normalized == "CANCELLED" || normalized == "REJECTED"
    }

    fun isCompletedStatus(status: String): Boolean {
        val normalized = status.trim().uppercase(Locale.ROOT)
        return normalized == "COMPLETED" || normalized == "DELIVERED"
    }

    /**
     * Resolves the current selling unit price for [product] and [unitType] matching the
     * web storefront's `public_catalog` base price and `packs` tiers.
     */
    fun resolveCurrentCatalogUnitPrice(product: Product, unitType: String): Double {
        val cleanUnit = unitType.trim()
        val baseUnit = product.unitType.trim().ifBlank { "piece" }

        if (cleanUnit.isEmpty() || cleanUnit.equals(baseUnit, ignoreCase = true)) {
            return BillDiscountCalculator.round2(product.sellingPrice.coerceAtLeast(0.0))
        }

        val packs = OnlineCatalogPublisher.extractPacks(product)
        val matchedPack = packs.firstOrNull { pack ->
            val packUnit = pack["unit"]?.toString()?.trim().orEmpty()
            packUnit.equals(cleanUnit, ignoreCase = true)
        }
        val packPrice = (matchedPack?.get("price") as? Number)?.toDouble()
        if (packPrice != null && packPrice.isFinite() && packPrice > 0.0) {
            return BillDiscountCalculator.round2(packPrice)
        }

        val retail = PosCartLogic.resolveRetailUnitPrice(product, cleanUnit)
        return BillDiscountCalculator.round2(retail.coerceAtLeast(0.0))
    }

    /**
     * Compares each item in a pending online order against current catalog selling prices and stock
     * availability. Flags tampered prices, changed pack prices, hidden/missing items, and out-of-stock
     * quantities so staff review before accepting. Never auto-rejects.
     */
    fun reviewOrder(
        order: OnlineOrder,
        productMap: Map<String, Product>
    ): OnlineOrderReview {
        val cumulativeBaseNeededByProduct = mutableMapOf<String, Double>()
        for (item in order.items) {
            val prod = productMap[item.productId] ?: continue
            val factor = PosCartLogic.toBaseMultiplier(prod, item.unitType)
            val baseQty = (item.quantity.coerceAtLeast(0.0) * factor)
            cumulativeBaseNeededByProduct[prod.id] =
                (cumulativeBaseNeededByProduct[prod.id] ?: 0.0) + baseQty
        }

        var expectedTotal = 0.0
        var anyPriceChanged = false
        var anyOutOfStock = false
        var anyUnavailable = false

        val itemReviews = order.items.map { item ->
            val prod = productMap[item.productId]
            if (prod == null) {
                anyUnavailable = true
                anyOutOfStock = true
                expectedTotal += item.subtotal.coerceAtLeast(0.0)
                OnlineOrderItemReview(
                    item = item,
                    product = null,
                    currentCatalogUnitPrice = null,
                    expectedSubtotal = null,
                    requestedBaseQty = item.quantity.coerceAtLeast(0.0),
                    availableBaseStock = 0.0,
                    isMissingProduct = true,
                    isHiddenOnline = false,
                    isPriceChanged = false,
                    isOutOfStock = true
                )
            } else {
                val catalogPrice = resolveCurrentCatalogUnitPrice(prod, item.unitType)
                val lineExpectedSubtotal = BillDiscountCalculator.round2(catalogPrice * item.quantity.coerceAtLeast(0.0))
                expectedTotal += lineExpectedSubtotal

                val factor = PosCartLogic.toBaseMultiplier(prod, item.unitType)
                val requestedBase = PosCartLogic.roundClean(item.quantity.coerceAtLeast(0.0) * factor, 3)
                val cumulativeBase = PosCartLogic.roundClean(
                    cumulativeBaseNeededByProduct[prod.id] ?: requestedBase,
                    3
                )
                val availableStock = prod.currentStock.coerceAtLeast(0.0)

                val hiddenOnline = !prod.isOnlineVisible
                val outOfStock = availableStock <= STOCK_EPSILON || cumulativeBase > availableStock + STOCK_EPSILON
                val unitPriceDiffers = abs(item.unitPrice - catalogPrice) > PRICE_TOLERANCE
                val lineSubtotalDiffers = abs(item.subtotal - lineExpectedSubtotal) > TOTAL_TOLERANCE
                val priceChanged = unitPriceDiffers || lineSubtotalDiffers

                if (hiddenOnline) anyUnavailable = true
                if (outOfStock) anyOutOfStock = true
                if (priceChanged) anyPriceChanged = true

                OnlineOrderItemReview(
                    item = item,
                    product = prod,
                    currentCatalogUnitPrice = catalogPrice,
                    expectedSubtotal = lineExpectedSubtotal,
                    requestedBaseQty = requestedBase,
                    availableBaseStock = availableStock,
                    isMissingProduct = false,
                    isHiddenOnline = hiddenOnline,
                    isPriceChanged = priceChanged,
                    isOutOfStock = outOfStock
                )
            }
        }

        val roundedExpectedTotal = BillDiscountCalculator.round2(expectedTotal)
        val orderedTotal = BillDiscountCalculator.round2(order.totalAmount)
        if (order.items.isNotEmpty() && !anyUnavailable && abs(orderedTotal - roundedExpectedTotal) > TOTAL_TOLERANCE) {
            anyPriceChanged = true
        }

        return OnlineOrderReview(
            orderId = order.id,
            items = itemReviews,
            hasPriceChanged = anyPriceChanged,
            hasOutOfStock = anyOutOfStock,
            hasUnavailableProduct = anyUnavailable,
            orderedTotal = orderedTotal,
            expectedCatalogTotal = roundedExpectedTotal
        )
    }

    /**
     * Suggests an existing Khata customer matching the online order's phone number (last 10 digits)
     * or exact name to speed up Credit selection.
     */
    fun findMatchingKhataCustomer(order: OnlineOrder, customers: List<Customer>): Customer? {
        val orderDigits = order.customerPhone.filter { it.isDigit() }.takeLast(10)
        if (orderDigits.length >= 10) {
            val phoneMatch = customers.firstOrNull { cust ->
                cust.phone.filter { it.isDigit() }.takeLast(10) == orderDigits
            }
            if (phoneMatch != null) return phoneMatch
        }
        val orderName = order.customerName.trim()
        if (orderName.isNotBlank()) {
            return customers.firstOrNull { it.name.trim().equals(orderName, ignoreCase = true) }
        }
        return null
    }

    /**
     * Builds the complete atomic plan to convert an [OnlineOrder] into a real POS [Sale] with
     * stock deductions (honoring pack/unit conversions), cost & profit calculation, optional
     * Khata [LedgerEntry] + customer balance update, and order status metadata.
     */
    fun buildCompletionPlan(
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        existingProductsMap: Map<String, Product>,
        existingCustomerLedgerEntries: List<LedgerEntry> = emptyList(),
        staffName: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Result<OnlineOrderCompletionPlan> {
        if (order.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Order ID is missing."))
        }
        if (isCancelledOrRejectedStatus(order.status)) {
            return Result.failure(IllegalStateException("Cancelled or rejected orders cannot be completed."))
        }
        if (order.items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot complete an order with no items."))
        }

        val normalizedMode = when (paymentMode.trim().uppercase(Locale.ROOT)) {
            PosCreditSaleLogic.PAYMENT_MODE_UPI -> PosCreditSaleLogic.PAYMENT_MODE_UPI
            PosCreditSaleLogic.PAYMENT_MODE_CREDIT -> PosCreditSaleLogic.PAYMENT_MODE_CREDIT
            PosCreditSaleLogic.PAYMENT_MODE_CASH -> PosCreditSaleLogic.PAYMENT_MODE_CASH
            else -> return Result.failure(IllegalArgumentException("Invalid payment mode: $paymentMode"))
        }

        if (normalizedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT && selectedCustomer == null) {
            return Result.failure(IllegalArgumentException(PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN))
        }

        val saleId = deterministicSaleId(order.id)
        val orderRefId = order.orderNumber.trim().ifBlank { order.id.trim() }
        val onlineOrderLabel = formatOnlineOrderLabel(orderRefId)

        val originalProductsMap = linkedMapOf<String, Product>()
        val updatedProductsMap = linkedMapOf<String, Product>()

        val saleItems = order.items.mapIndexed { index, item ->
            val currentProd = updatedProductsMap[item.productId]
                ?: existingProductsMap[item.productId]?.also { original ->
                    originalProductsMap[original.id] = original
                }

            val resolvedMrp = if (currentProd != null) {
                if (item.unitType.trim().equals("box", ignoreCase = true) && currentProd.boxMrp > 0.0) {
                    currentProd.boxMrp
                } else {
                    currentProd.mrp
                }
            } else {
                0.0
            }

            val unitCost = if (currentProd != null) {
                SaleCostCalculator.resolveUnitCost(currentProd, item.unitType)
            } else {
                0.0
            }

            val lineSubtotal = BillDiscountCalculator.round2(
                if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
            )

            val rawSaleItem = SaleItem(
                id = deterministicSaleItemId(saleId, index),
                saleId = saleId,
                productId = item.productId,
                productNameEn = item.nameEn.ifBlank { currentProd?.nameEn.orEmpty() },
                productNameBn = item.nameBn.ifBlank { currentProd?.nameBn.orEmpty() },
                unitType = item.unitType.ifBlank { currentProd?.unitType ?: "piece" },
                quantity = item.quantity,
                unitPrice = item.unitPrice,
                costPrice = unitCost,
                subtotal = lineSubtotal,
                totalCost = unitCost * item.quantity,
                mrp = resolvedMrp,
                variantBarcode = "",
                billDiscountShare = 0.0
            )
            val normalizedItem = SaleCostCalculator.normalizeSaleItem(rawSaleItem, currentProd)

            if (currentProd != null) {
                val baseMultiplier = PosCartLogic.toBaseMultiplier(currentProd, item.unitType)
                val deductBaseQty = item.quantity.coerceAtLeast(0.0) * baseMultiplier
                val nextStock = PosCartLogic.roundClean(
                    (currentProd.currentStock - deductBaseQty).coerceAtLeast(0.0),
                    3
                )
                updatedProductsMap[currentProd.id] = currentProd.copy(
                    currentStock = nextStock,
                    needsSync = true
                )
            }

            normalizedItem
        }

        val itemsSubtotal = BillDiscountCalculator.round2(saleItems.sumOf { it.subtotal })
        val finalAmount = BillDiscountCalculator.round2(
            if (order.totalAmount > 0.0) order.totalAmount else itemsSubtotal
        )
        val discount = BillDiscountCalculator.round2((itemsSubtotal - finalAmount).coerceAtLeast(0.0))
        val discountedItems = if (discount > 0.005) {
            BillDiscountCalculator.applyProportionalDiscountToSaleItems(saleItems, discount)
        } else {
            saleItems
        }

        val totalCost = discountedItems.sumOf { it.totalCost }
        val grossProfit = BillDiscountCalculator.round2(finalAmount - totalCost)

        val isCredit = normalizedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT
        val resolvedCustomerName = when {
            selectedCustomer != null && selectedCustomer.name.isNotBlank() -> selectedCustomer.name
            order.customerName.isNotBlank() -> order.customerName.trim()
            else -> "Online Customer"
        }

        val sale = Sale(
            id = saleId,
            datetime = nowMs,
            totalAmount = itemsSubtotal,
            discount = discount,
            discountType = if (discount > 0.005) BillDiscountType.AMOUNT.name else "",
            discountValue = discount,
            finalAmount = finalAmount,
            paymentMode = normalizedMode,
            customerId = selectedCustomer?.id ?: "",
            customerName = resolvedCustomerName,
            isHeld = false,
            notes = onlineOrderLabel,
            receivedAmount = if (isCredit) 0.0 else finalAmount,
            dueAmount = if (isCredit) finalAmount else 0.0,
            previousBalance = if (isCredit) (selectedCustomer?.balance ?: 0.0) else 0.0,
            staffId = ONLINE_STORE_STAFF_ID,
            staffName = staffName.trim().ifBlank { "Online Store" },
            dueDate = "",
            needsSync = true
        )

        val repoValidation = PosCreditSaleLogic.validateRepositorySale(sale)
        if (repoValidation.isFailure) {
            return Result.failure(repoValidation.exceptionOrNull() ?: IllegalArgumentException("Invalid sale"))
        }

        var ledgerEntry: LedgerEntry? = null
        var updatedCustomer: Customer? = null
        if (isCredit && selectedCustomer != null && finalAmount > 0.005) {
            val ledgerId = deterministicLedgerId(order.id)
            val entry = LedgerEntry(
                id = ledgerId,
                partyType = "CUSTOMER",
                partyId = selectedCustomer.id,
                partyName = selectedCustomer.name,
                type = "SALE_CREDIT",
                amount = finalAmount,
                datetime = nowMs,
                note = "$onlineOrderLabel (Credit)",
                referenceId = saleId,
                dueDate = "",
                needsSync = true
            )
            val entriesWithoutSelf = existingCustomerLedgerEntries.filterNot { it.id == ledgerId }
            val newBalance = LedgerCalculator.calculateCustomerBalance(
                selectedCustomer.id,
                entriesWithoutSelf + entry
            )
            ledgerEntry = entry
            updatedCustomer = selectedCustomer.copy(
                balance = newBalance,
                needsSync = true
            )
        }

        val orderPaymentStatus = if (isCredit) "CREDIT" else "PAID"
        val shouldIncrementCompletedCount =
            !isCompletedStatus(order.status) && order.customerId.isNotBlank()

        return Result.success(
            OnlineOrderCompletionPlan(
                order = order,
                sale = sale,
                saleItems = discountedItems,
                originalProducts = originalProductsMap.values.toList(),
                updatedProducts = updatedProductsMap.values.toList(),
                originalCustomer = if (isCredit) selectedCustomer else null,
                updatedCustomer = updatedCustomer,
                ledgerEntry = ledgerEntry,
                orderPaymentStatus = orderPaymentStatus,
                orderPaymentMode = normalizedMode,
                orderRefId = orderRefId,
                shouldIncrementCompletedOrderCount = shouldIncrementCompletedCount,
                totalCost = totalCost,
                grossProfit = grossProfit,
                completedAtMs = nowMs
            )
        )
    }
}
