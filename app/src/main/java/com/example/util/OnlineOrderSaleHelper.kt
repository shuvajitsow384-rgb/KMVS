package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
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
    val completedAtMs: Long,
    val discountType: String = "",
    val discountValue: Double = 0.0,
    val discountAmount: Double = 0.0,
    val finalTotal: Double = sale.finalAmount,
    val extraLedgerEntries: List<LedgerEntry> = emptyList(),
    val productBaseDeductions: Map<String, Double> = emptyMap(),
    val roundOffPaise: Long = 0L,
    val deliveryChargePaise: Long = 0L,
    val deliveryChargeWaiveReason: String = "",
    val discountPaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val discountReason: String = "",
    val discountApprovedBy: String = "",
    val utrLast4: String = "",
    val dueAddedPaise: Long = 0L,
    val khataDepositPaise: Long = 0L
) {
    val allLedgerEntries: List<LedgerEntry>
        get() = listOfNotNull(ledgerEntry) + extraLedgerEntries
}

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
    const val ONLINE_DEPOSIT_LEDGER_ID_PREFIX = "online_deposit_"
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

    fun deterministicDepositLedgerId(orderId: String): String =
        "$ONLINE_DEPOSIT_LEDGER_ID_PREFIX${orderId.trim()}"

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
        nowMs: Long = System.currentTimeMillis(),
        discountType: BillDiscountType = BillDiscountType.AMOUNT,
        discountValue: Double = 0.0,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        roundOffPaise: Long = 0L,
        receivedAmountPaise: Long? = null,
        dueAmountPaise: Long? = null,
        khataDepositPaise: Long = 0L,
        discountReason: String = "",
        discountApprovedBy: String = "",
        utrLast4: String = "",
        discountPaiseOverride: Long? = null,
        deliveryChargePaise: Long = 0L,
        deliveryChargeWaiveReason: String = "",
        staffId: String = ""
    ): Result<OnlineOrderCompletionPlan> {
        if (order.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Order ID is missing."))
        }
        if (isCompletedStatus(order.status)) {
            return Result.failure(
                IllegalStateException("Order #${order.orderNumber.ifBlank { order.id }} is already completed.")
            )
        }
        if (isCancelledOrRejectedStatus(order.status)) {
            return Result.failure(IllegalStateException("Cancelled or rejected orders cannot be completed."))
        }
        if (order.items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot complete an order with no items."))
        }

        val rawModeTrimmed = paymentMode.trim()
        if (rawModeTrimmed.isBlank() || rawModeTrimmed.equals("HOLD", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Invalid payment mode: $paymentMode"))
        }
        val normalizedMode = PaymentModeRegistry.canonicalStorageKey(rawModeTrimmed, configuredPaymentModes)
        val isCreditMode = PaymentModeRegistry.isCreditMode(normalizedMode)

        val saleId = deterministicSaleId(order.id)
        val orderRefId = order.orderNumber.trim().ifBlank { order.id.trim() }
        val onlineOrderLabel = formatOnlineOrderLabel(orderRefId)

        val originalProductsMap = linkedMapOf<String, Product>()
        val updatedProductsMap = linkedMapOf<String, Product>()
        val productBaseDeductions = linkedMapOf<String, Double>()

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
                productBaseDeductions[currentProd.id] = PosCartLogic.roundClean(
                    (productBaseDeductions[currentProd.id] ?: 0.0) + deductBaseQty,
                    3
                )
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

        // Pure integer paise totals: Subtotal - Discount = Amount before round-off; + RoundOff = Payable.
        val itemsSubtotalPaise = saleItems.sumOf { CompleteOrderCheckoutLogic.rupeesToPaise(it.subtotal) }
        val orderSubtotalPaise = CompleteOrderCheckoutLogic.computeOrderSubtotalPaise(order)
        val effectiveSubtotalPaise = if (orderSubtotalPaise > 0L) orderSubtotalPaise else itemsSubtotalPaise
        val orderSubtotal = CompleteOrderCheckoutLogic.paiseToRupees(effectiveSubtotalPaise)

        if (!discountValue.isFinite() || discountValue < 0.0) {
            return Result.failure(IllegalArgumentException("Discount cannot be negative."))
        }
        if (discountType == BillDiscountType.PERCENT && discountValue > 100.0 + 0.005) {
            return Result.failure(IllegalArgumentException("Discount percentage cannot exceed 100%."))
        }
        if (discountType == BillDiscountType.AMOUNT &&
            discountPaiseOverride == null &&
            discountValue > orderSubtotal + 0.005
        ) {
            return Result.failure(
                IllegalArgumentException(
                    "Discount (₹${BillDiscountCalculator.format2(discountValue)}) cannot exceed subtotal (₹${BillDiscountCalculator.format2(orderSubtotal)})."
                )
            )
        }

        val explicitDiscountPaise = when {
            discountPaiseOverride != null -> discountPaiseOverride.coerceIn(0L, effectiveSubtotalPaise)
            discountType == BillDiscountType.AMOUNT -> {
                CompleteOrderCheckoutLogic.rupeesToPaise(discountValue).coerceIn(0L, effectiveSubtotalPaise)
            }
            else -> {
                val bps = CompleteOrderCheckoutLogic.rupeesToPaise(discountValue).coerceIn(0L, 10_000L)
                ((effectiveSubtotalPaise * bps) + 5_000L) / 10_000L
            }
        }

        val safeDeliveryChargePaise = if (order.isDeliveryOrder) {
            deliveryChargePaise.coerceAtLeast(0L)
        } else {
            0L
        }
        val cleanDeliveryWaiveReason = deliveryChargeWaiveReason.trim()

        // Totals order: Item subtotal - Discount + Delivery charge, then Round-off = Payable.
        val itemTotalAfterDiscountPaise = (effectiveSubtotalPaise - explicitDiscountPaise).coerceAtLeast(0L)
        val amountBeforeRoundOffPaise = (itemTotalAfterDiscountPaise + safeDeliveryChargePaise).coerceAtLeast(0L)
        val payablePaise = (amountBeforeRoundOffPaise + roundOffPaise).coerceAtLeast(0L)

        // Keep deliveryChargePaise & roundOffPaise strictly separate from discount and item prices!
        val explicitDiscountAmount = CompleteOrderCheckoutLogic.paiseToRupees(explicitDiscountPaise)
        val finalAmount = CompleteOrderCheckoutLogic.paiseToRupees(payablePaise)
        val storedDiscountType = if (explicitDiscountPaise > 0L) discountType.storageKey else ""
        val storedDiscountValue = if (explicitDiscountPaise > 0L) BillDiscountCalculator.round2(discountValue) else 0.0
        val computedDiscountPercent = if (effectiveSubtotalPaise > 0L && explicitDiscountPaise > 0L) {
            java.math.BigDecimal.valueOf(explicitDiscountPaise)
                .multiply(java.math.BigDecimal.valueOf(100L))
                .divide(java.math.BigDecimal.valueOf(effectiveSubtotalPaise), 2, java.math.RoundingMode.HALF_UP)
                .toDouble()
        } else {
            0.0
        }

        val effectiveSaleSubtotal = CompleteOrderCheckoutLogic.paiseToRupees(
            if (itemsSubtotalPaise >= effectiveSubtotalPaise - 1L) itemsSubtotalPaise else effectiveSubtotalPaise
        )
        val discountedItems = if (explicitDiscountPaise > 0L) {
            BillDiscountCalculator.applyProportionalDiscountToSaleItems(saleItems, explicitDiscountAmount)
        } else {
            saleItems
        }

        val totalCost = discountedItems.sumOf { it.totalCost }
        val productRevenueForGrossProfit = CompleteOrderCheckoutLogic.paiseToRupees(
            (payablePaise - safeDeliveryChargePaise).coerceAtLeast(0L)
        )
        val grossProfit = BillDiscountCalculator.round2(productRevenueForGrossProfit - totalCost)

        // Resolve paid / due / excess-adjusted-to-due strictly in paise
        val resolvedDuePaise = when {
            dueAmountPaise != null -> dueAmountPaise.coerceIn(0L, payablePaise)
            isCreditMode -> payablePaise
            else -> 0L
        }
        val resolvedAppliedPaidPaise = when {
            receivedAmountPaise != null -> receivedAmountPaise.coerceAtLeast(0L)
            isCreditMode -> 0L
            else -> (payablePaise - resolvedDuePaise).coerceAtLeast(0L)
        }

        val creditLedgerId = deterministicLedgerId(order.id)
        val depositLedgerId = deterministicDepositLedgerId(order.id)
        val entriesWithoutSelf = existingCustomerLedgerEntries.filterNot {
            it.id == creditLedgerId || it.id == depositLedgerId
        }
        val preSaleBalanceDouble = if (selectedCustomer != null) {
            if (entriesWithoutSelf.isNotEmpty()) {
                LedgerCalculator.calculateCustomerBalance(selectedCustomer.id, entriesWithoutSelf)
            } else {
                selectedCustomer.balance.coerceAtLeast(0.0)
            }
        } else {
            0.0
        }
        val preSaleBalancePaise = CompleteOrderCheckoutLogic.rupeesToPaise(preSaleBalanceDouble).coerceAtLeast(0L)
        // Adjust-to-due is strictly capped at customer's previous due
        val effectiveKhataDepositPaise = if (selectedCustomer != null && preSaleBalancePaise > 0L) {
            khataDepositPaise.coerceIn(0L, preSaleBalancePaise)
        } else {
            0L
        }

        val needsCustomer = isCreditMode || resolvedDuePaise > 0L || effectiveKhataDepositPaise > 0L
        if (needsCustomer && selectedCustomer == null) {
            return Result.failure(IllegalArgumentException(PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN))
        }

        val resolvedCustomerName = when {
            selectedCustomer != null && selectedCustomer.name.isNotBlank() -> selectedCustomer.name
            order.customerName.isNotBlank() -> order.customerName.trim()
            else -> "Online Customer"
        }

        val persistedReceivedPaise = when {
            effectiveKhataDepositPaise > 0L -> maxOf(resolvedAppliedPaidPaise, payablePaise + effectiveKhataDepositPaise)
            else -> resolvedAppliedPaidPaise
        }
        val cleanDiscountReason = discountReason.trim()
        val cleanApprovedBy = discountApprovedBy.trim()
        val cleanUtrLast4 = CompleteOrderCheckoutLogic.sanitizeUtrLast4(utrLast4)

        val sale = Sale(
            id = saleId,
            datetime = nowMs,
            totalAmount = effectiveSaleSubtotal,
            discount = explicitDiscountAmount,
            discountType = storedDiscountType,
            discountValue = storedDiscountValue,
            finalAmount = finalAmount,
            paymentMode = normalizedMode,
            customerId = selectedCustomer?.id ?: "",
            customerName = resolvedCustomerName,
            isHeld = false,
            notes = onlineOrderLabel,
            receivedAmount = CompleteOrderCheckoutLogic.paiseToRupees(persistedReceivedPaise),
            dueAmount = CompleteOrderCheckoutLogic.paiseToRupees(resolvedDuePaise),
            previousBalance = if (needsCustomer) preSaleBalanceDouble else 0.0,
            khataDeposit = CompleteOrderCheckoutLogic.paiseToRupees(effectiveKhataDepositPaise),
            staffId = staffId.trim().ifBlank { ONLINE_STORE_STAFF_ID },
            staffName = staffName.trim().ifBlank { "Online Store" },
            dueDate = "",
            roundOffPaise = roundOffPaise,
            discountReason = cleanDiscountReason,
            discountApprovedBy = cleanApprovedBy,
            utrLast4 = cleanUtrLast4,
            deliveryChargePaise = safeDeliveryChargePaise,
            deliveryChargeWaiveReason = cleanDeliveryWaiveReason,
            discountPaise = explicitDiscountPaise,
            discountPercent = computedDiscountPercent,
            approvedBy = cleanApprovedBy.ifBlank { null },
            needsSync = true
        )

        val repoValidation = PosCreditSaleLogic.validateRepositorySale(sale)
        if (repoValidation.isFailure) {
            return Result.failure(repoValidation.exceptionOrNull() ?: IllegalArgumentException("Invalid sale"))
        }

        var creditLedgerEntry: LedgerEntry? = null
        val extraLedgers = mutableListOf<LedgerEntry>()
        var updatedCustomer: Customer? = null

        if (selectedCustomer != null && (resolvedDuePaise > 0L || effectiveKhataDepositPaise > 0L)) {
            if (resolvedDuePaise > 0L) {
                val creditNote = if (resolvedAppliedPaidPaise > 0L) {
                    "$onlineOrderLabel (Split Credit)"
                } else {
                    "$onlineOrderLabel (Credit)"
                }
                creditLedgerEntry = LedgerEntry(
                    id = creditLedgerId,
                    partyType = "CUSTOMER",
                    partyId = selectedCustomer.id,
                    partyName = selectedCustomer.name,
                    type = "SALE_CREDIT",
                    amount = CompleteOrderCheckoutLogic.paiseToRupees(resolvedDuePaise),
                    datetime = nowMs,
                    note = creditNote,
                    referenceId = saleId,
                    dueDate = "",
                    needsSync = true
                )
            }
            if (effectiveKhataDepositPaise > 0L) {
                extraLedgers.add(
                    LedgerEntry(
                        id = depositLedgerId,
                        partyType = "CUSTOMER",
                        partyId = selectedCustomer.id,
                        partyName = selectedCustomer.name,
                        type = "PAYMENT_RECEIVED",
                        amount = CompleteOrderCheckoutLogic.paiseToRupees(effectiveKhataDepositPaise),
                        datetime = nowMs,
                        note = "Adjusted excess cash from $onlineOrderLabel",
                        referenceId = saleId,
                        dueDate = "",
                        needsSync = true
                    )
                )
            }
            val newEntries = listOfNotNull(creditLedgerEntry) + extraLedgers
            val newBalance = if (entriesWithoutSelf.isNotEmpty()) {
                LedgerCalculator.calculateCustomerBalance(
                    selectedCustomer.id,
                    entriesWithoutSelf + newEntries
                )
            } else {
                CompleteOrderCheckoutLogic.paiseToRupees(
                    (preSaleBalancePaise + resolvedDuePaise - effectiveKhataDepositPaise).coerceAtLeast(0L)
                )
            }
            updatedCustomer = selectedCustomer.copy(
                balance = newBalance,
                needsSync = true
            )
        }

        val orderPaymentStatus = when {
            resolvedDuePaise > 0L && resolvedAppliedPaidPaise > 0L -> "PARTIAL"
            resolvedDuePaise > 0L || isCreditMode -> "CREDIT"
            else -> "PAID"
        }
        val shouldIncrementCompletedCount =
            !isCompletedStatus(order.status) && order.customerId.isNotBlank()

        return Result.success(
            OnlineOrderCompletionPlan(
                order = order,
                sale = sale,
                saleItems = discountedItems,
                originalProducts = originalProductsMap.values.toList(),
                updatedProducts = updatedProductsMap.values.toList(),
                originalCustomer = if (updatedCustomer != null) selectedCustomer else null,
                updatedCustomer = updatedCustomer,
                ledgerEntry = creditLedgerEntry,
                orderPaymentStatus = orderPaymentStatus,
                orderPaymentMode = normalizedMode,
                orderRefId = orderRefId,
                shouldIncrementCompletedOrderCount = shouldIncrementCompletedCount,
                totalCost = totalCost,
                grossProfit = grossProfit,
                completedAtMs = nowMs,
                discountType = storedDiscountType,
                discountValue = storedDiscountValue,
                discountAmount = explicitDiscountAmount,
                finalTotal = finalAmount,
                extraLedgerEntries = extraLedgers,
                productBaseDeductions = productBaseDeductions,
                roundOffPaise = roundOffPaise,
                deliveryChargePaise = safeDeliveryChargePaise,
                deliveryChargeWaiveReason = cleanDeliveryWaiveReason,
                discountPaise = explicitDiscountPaise,
                discountPercent = computedDiscountPercent,
                discountReason = cleanDiscountReason,
                discountApprovedBy = cleanApprovedBy,
                utrLast4 = cleanUtrLast4,
                dueAddedPaise = resolvedDuePaise,
                khataDepositPaise = effectiveKhataDepositPaise
            )
        )
    }
}
