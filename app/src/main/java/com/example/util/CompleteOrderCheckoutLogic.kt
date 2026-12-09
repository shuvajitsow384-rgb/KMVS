package com.example.util

import com.example.data.model.Customer
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Product
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

enum class OrderRoundOffMode(val storageKey: String) {
    OFF("OFF"),
    NEAREST_1("NEAREST_1"),
    DOWN_1("DOWN_1")
}

enum class SplitUpfrontMethod(val storageKey: String) {
    CASH(PosCreditSaleLogic.PAYMENT_MODE_CASH),
    UPI(PosCreditSaleLogic.PAYMENT_MODE_UPI)
}

enum class ExcessCashAction {
    RETURN_CHANGE,
    ADJUST_TO_DUE
}

enum class WebChargeMismatchChoice {
    USE_WEB_LOCKED,
    USE_EXPECTED_SETTINGS
}

sealed class OrderPaymentChoice {
    data object Cash : OrderPaymentChoice()
    data object Upi : OrderPaymentChoice()
    data object Credit : OrderPaymentChoice()
    data object Split : OrderPaymentChoice()
    data class Custom(val storageKey: String, val label: String) : OrderPaymentChoice()
}

data class DeliveryChargePolicy(
    val enabled: Boolean = true,
    val chargePaise: Long = CompleteOrderCheckoutLogic.DEFAULT_DELIVERY_CHARGE_PAISE,
    val freeAbovePaise: Long = CompleteOrderCheckoutLogic.DEFAULT_FREE_DELIVERY_ABOVE_PAISE
)

data class OrderPricingBreakdown(
    val subtotalPaise: Long,
    val discountType: BillDiscountType,
    val discountInputValuePaiseOrBps: Long,
    val discountPaise: Long,
    val discountWasCapped: Boolean,
    val amountBeforeRoundOffPaise: Long,
    val roundOffMode: OrderRoundOffMode,
    val roundOffPaise: Long,
    val payablePaise: Long,
    val totalCostPaise: Long,
    val isBelowCost: Boolean,
    val lossPaise: Long,
    val maxDiscountWithoutApprovalPct: Int,
    val requiresDiscountApproval: Boolean,
    val itemTotalAfterDiscountPaise: Long = (subtotalPaise - discountPaise).coerceAtLeast(0L),
    val isDeliveryOrder: Boolean = false,
    val deliveryChargeEnabled: Boolean = false,
    val autoDeliveryChargePaise: Long = 0L,
    val deliveryChargePaise: Long = 0L,
    val isFreeDeliveryApplied: Boolean = false,
    val freeDeliveryThresholdPaise: Long = 0L,
    val amountNeededForFreeDeliveryPaise: Long = 0L,
    val isDeliveryChargeOverridden: Boolean = false,
    val deliveryChargeOverrideReason: String = "",
    val deliveryOverrideBlockedForStaff: Boolean = false,
    val isWebChargeLocked: Boolean = false,
    val webLockedDeliveryChargePaise: Long = 0L,
    val expectedDeliveryChargePaise: Long = 0L,
    val hasWebChargeMismatch: Boolean = false,
    val webChargeMismatchChoice: WebChargeMismatchChoice = WebChargeMismatchChoice.USE_WEB_LOCKED,
    val discountPercent: Double = if (subtotalPaise > 0L) (discountPaise * 100.0) / subtotalPaise.toDouble() else 0.0
) {
    val hasDiscount: Boolean get() = discountPaise > 0L
    val hasDeliveryCharge: Boolean get() = deliveryChargePaise > 0L
    val hasRoundOff: Boolean get() = roundOffPaise != 0L
    val showAmountBeforeRoundOff: Boolean get() = (hasDiscount || hasDeliveryCharge) && hasRoundOff
}

data class OrderStockShortage(
    val productId: String,
    val productName: String,
    val unitType: String,
    val baseUnitType: String,
    val requestedBaseQty: Double,
    val availableBaseStock: Double,
    val isMissingProduct: Boolean
)

data class OrderSettlementEvaluation(
    val paymentChoice: OrderPaymentChoice?,
    val effectiveStoragePaymentMode: String,
    val receivedCashOrUpiPaise: Long,
    val appliedToBillPaise: Long,
    val dueToKhataPaise: Long,
    val excessPaise: Long,
    val changeToReturnPaise: Long,
    val adjustToDuePaise: Long,
    val maxAdjustableToDuePaise: Long,
    val shortfallPaise: Long,
    val canOfferPutRestOnKhata: Boolean,
    val customerPreviousDuePaise: Long,
    val customerCreditLimitPaise: Long,
    val customerProjectedDuePaise: Long,
    val isOverCreditLimit: Boolean,
    val overCreditLimitByPaise: Long,
    val needsCustomer: Boolean,
    val needsUpiConfirmation: Boolean,
    val upiQrAmountPaise: Long,
    val blockingReasons: List<String>
) {
    val canComplete: Boolean get() = blockingReasons.isEmpty() && paymentChoice != null
}

/**
 * Complete Order & Record Sale request payload carrying exact integer paise (Long) money values,
 * round-off metadata, discount protection & approval audit fields, split/excess settlement, and UTR.
 */
data class OnlineOrderCompletionRequest(
    val order: OnlineOrder,
    val paymentMode: String,
    val selectedCustomer: Customer?,
    val staffId: String = "",
    val staffName: String = "",
    val discountType: BillDiscountType = BillDiscountType.AMOUNT,
    val discountValue: Double = 0.0,
    val discountPaise: Long = 0L,
    val deliveryChargePaise: Long = 0L,
    val deliveryChargeWaiveReason: String = "",
    val roundOffPaise: Long = 0L,
    val payablePaise: Long = 0L,
    val receivedAmountPaise: Long = 0L,
    val dueAmountPaise: Long = 0L,
    val khataDepositPaise: Long = 0L,
    val discountReason: String = "",
    val discountApprovedBy: String = "",
    val utrLast4: String = "",
    val isSplitPayment: Boolean = false,
    val splitUpfrontMode: String = ""
)

/**
 * Pure-Kotlin paise-only (Long) calculator & validator for the "Complete Order & Record Sale" flow.
 * All monetary arithmetic uses integer paise (100L = ₹1.00) with zero Double drift.
 */
object CompleteOrderCheckoutLogic {

    const val DEFAULT_MAX_DISCOUNT_WITHOUT_APPROVAL_PCT = 10
    const val DEFAULT_DELIVERY_CHARGE_PAISE = 2_000L // Rs 20
    const val DEFAULT_FREE_DELIVERY_ABOVE_PAISE = 50_000L // Rs 500 (0 = never free)
    val DISCOUNT_REASONS: List<String> = listOf(
        "Regular customer",
        "Damaged",
        "Bulk",
        "Other"
    )
    val CASH_QUICK_CHIP_PAISE: List<Long> = listOf(10_000L, 20_000L, 50_000L) // ₹100, ₹200, ₹500
    private const val STOCK_EPSILON = 1e-6

    /**
     * Converts a rupee Double (from legacy model fields) into exact integer paise via [BigDecimal].
     */
    fun rupeesToPaise(amount: Double): Long {
        if (!amount.isFinite()) return 0L
        return BigDecimal.valueOf(amount)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }

    /**
     * Converts integer paise back to Double strictly at persistence/display boundaries.
     */
    fun paiseToRupees(paise: Long): Double {
        return BigDecimal.valueOf(paise, 2).toDouble()
    }

    /**
     * Parses a decimal rupee input string directly to non-negative paise via [BigDecimal] (no Double).
     * Returns null on empty, negative, or invalid input.
     */
    fun parseNonNegativeRupeesToPaise(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (!Regex("^\\d+(\\.\\d{0,2})?$|^\\.\\d{1,2}$").matches(trimmed)) return null
        return try {
            val bd = BigDecimal(trimmed)
            if (bd < BigDecimal.ZERO) return null
            bd.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses a percentage string (0..100, up to 2 decimals) into basis points (0..10000).
     * Returns null on empty, negative, or invalid input.
     */
    fun parseNonNegativePercentToBps(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (!Regex("^\\d+(\\.\\d{0,2})?$|^\\.\\d{1,2}$").matches(trimmed)) return null
        return try {
            val bd = BigDecimal(trimmed)
            if (bd < BigDecimal.ZERO) return null
            bd.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Validates decimal user keystrokes: accepts digits and up to one dot with at most 2 decimal places.
     * Rejects negatives (`-`), letters, and invalid punctuation.
     */
    fun isAcceptableDecimalInput(raw: String): Boolean {
        if (raw.isEmpty()) return true
        return Regex("^\\d*\\.?\\d{0,2}$").matches(raw)
    }

    /**
     * Sanitizes UTR last-4 input to at most 4 ASCII alphanumeric/digit characters.
     */
    fun sanitizeUtrLast4(raw: String): String {
        return raw.filter { it.isDigit() }.take(4)
    }

    /**
     * Formats integer paise as exact two-decimal rupees without currency symbol (e.g. `12345L -> "123.45"`, `-3L -> "-0.03"`).
     */
    fun formatPaisePlain(paise: Long): String {
        val sign = if (paise < 0L) "-" else ""
        val absVal = abs(paise)
        val rupees = absVal / 100L
        val rem = absVal % 100L
        return "$sign$rupees.${rem.toString().padStart(2, '0')}"
    }

    /**
     * Formats integer paise with `₹` prefix (e.g. `12345L -> "₹123.45"`, `-3L -> "-₹0.03"`).
     */
    fun formatPaiseRupee(paise: Long): String {
        val sign = if (paise < 0L) "-" else ""
        val absVal = abs(paise)
        val rupees = absVal / 100L
        val rem = absVal % 100L
        return "${sign}₹$rupees.${rem.toString().padStart(2, '0')}"
    }

    /**
     * Formats signed round-off label (e.g. `-3L -> "Round off -0.03"`, `+40L -> "Round off +0.40"`).
     */
    fun formatRoundOffDisplay(roundOffPaise: Long, isBn: Boolean = false): String {
        val sign = if (roundOffPaise < 0L) "-" else "+"
        val formatted = "$sign${formatPaisePlain(abs(roundOffPaise))}"
        return if (isBn) "রাউন্ড অফ $formatted" else "Round off $formatted"
    }

    /**
     * Formats integer paise cleanly without trailing `.00` when whole rupees (e.g. `2000L -> "20"`, `2050L -> "20.50"`).
     */
    fun formatPaiseCompactRupees(paise: Long): String {
        val safe = paise.coerceAtLeast(0L)
        return if (safe % 100L == 0L) (safe / 100L).toString() else formatPaisePlain(safe)
    }

    /**
     * Formats the amber web-charge mismatch warning string.
     */
    fun formatWebChargeMismatchMessage(
        webChargePaise: Long,
        expectedChargePaise: Long,
        isBn: Boolean = false
    ): String {
        val webStr = formatPaiseCompactRupees(webChargePaise)
        val expStr = formatPaiseCompactRupees(expectedChargePaise)
        return if (isBn) {
            "চার্জ অমিল: ওয়েব ₹$webStr বনাম প্রত্যাশিত ₹$expStr"
        } else {
            "Charge mismatch: web Rs $webStr vs expected Rs $expStr"
        }
    }

    /**
     * Recomputes the expected delivery charge in integer paise from store settings against
     * the order's item subtotal (at order time, before any counter discount).
     */
    fun computeExpectedOrderDeliveryChargePaise(
        orderItemsSubtotalPaise: Long,
        isDeliveryOrder: Boolean,
        policy: DeliveryChargePolicy
    ): Long {
        if (!isDeliveryOrder || !policy.enabled) return 0L
        val charge = policy.chargePaise.coerceAtLeast(0L)
        if (charge <= 0L) return 0L
        val subtotal = orderItemsSubtotalPaise.coerceAtLeast(0L)
        if (subtotal <= 0L) return 0L
        val threshold = policy.freeAbovePaise.coerceAtLeast(0L)
        return if (threshold > 0L && subtotal >= threshold) 0L else charge
    }

    /**
     * Computes order subtotal in integer paise from [order].
     * Prefers exact `itemsSubtotalPaise` saved by web checkout when present.
     */
    fun computeOrderSubtotalPaise(order: OnlineOrder): Long {
        if (order.itemsSubtotalPaise > 0L) return order.itemsSubtotalPaise
        val itemsSumPaise = order.items.sumOf { item ->
            val subPaise = rupeesToPaise(item.subtotal)
            if (subPaise > 0L) {
                subPaise
            } else {
                BigDecimal.valueOf(item.unitPrice)
                    .multiply(BigDecimal.valueOf(item.quantity.coerceAtLeast(0.0)))
                    .movePointRight(2)
                    .setScale(0, RoundingMode.HALF_UP)
                    .toLong()
                    .coerceAtLeast(0L)
            }
        }
        val orderTotalPaise = rupeesToPaise(order.totalAmount)
        return if (orderTotalPaise > 0L) orderTotalPaise else itemsSumPaise
    }

    /**
     * Computes total item purchase cost in integer paise from [order] and live [productMap].
     */
    fun computeOrderTotalCostPaise(
        order: OnlineOrder,
        productMap: Map<String, Product>
    ): Long {
        return order.items.sumOf { item ->
            val product = productMap[item.productId]
            val unitCost = if (product != null) {
                SaleCostCalculator.resolveUnitCost(product, item.unitType)
            } else {
                0.0
            }
            if (!unitCost.isFinite() || unitCost <= 0.0) {
                0L
            } else {
                BigDecimal.valueOf(unitCost)
                    .multiply(BigDecimal.valueOf(item.quantity.coerceAtLeast(0.0)))
                    .movePointRight(2)
                    .setScale(0, RoundingMode.HALF_UP)
                    .toLong()
                    .coerceAtLeast(0L)
            }
        }
    }

    /**
     * Computes exact round-off delta in paise for [amountBeforeRoundOffPaise] under [mode]:
     * - [OrderRoundOffMode.OFF]: 0L
     * - [OrderRoundOffMode.NEAREST_1]: rounds to nearest ₹1 (50p+ rounds up, <50p rounds down)
     * - [OrderRoundOffMode.DOWN_1]: always floors down to ₹1 (0 or negative paise)
     */
    fun computeRoundOffPaise(
        amountBeforeRoundOffPaise: Long,
        mode: OrderRoundOffMode
    ): Long {
        val safe = amountBeforeRoundOffPaise.coerceAtLeast(0L)
        val rem = safe % 100L
        return when (mode) {
            OrderRoundOffMode.OFF -> 0L
            OrderRoundOffMode.NEAREST_1 -> when {
                rem == 0L -> 0L
                rem >= 50L -> 100L - rem
                else -> -rem
            }
            OrderRoundOffMode.DOWN_1 -> if (rem == 0L) 0L else -rem
        }
    }

    /**
     * Computes full paise-only pricing breakdown:
     * 1. Cap flat discount at ITEM subtotal ONLY (never includes delivery charge); cap percent at 0-100%.
     * 2. Item total after discount = Item subtotal - Discount.
     * 3. Delivery charge applies ONLY for Delivery orders when enabled. Free-delivery threshold
     *    compares item total AFTER discount against threshold (0 = never free).
     *    Owner/Admin can waive or edit the delivery charge per order with a reason; Staff cannot.
     * 4. Amount before round-off = Item subtotal - Discount + Delivery charge.
     * 5. Apply Round-off -> Payable.
     * 6. Evaluate discount approval threshold and below-cost loss (excluding delivery income).
     */
    fun calculatePricing(
        subtotalPaise: Long,
        totalCostPaise: Long,
        discountType: BillDiscountType,
        rawDiscountInput: String,
        roundOffMode: OrderRoundOffMode = OrderRoundOffMode.NEAREST_1,
        maxDiscountWithoutApprovalPct: Int = DEFAULT_MAX_DISCOUNT_WITHOUT_APPROVAL_PCT,
        isDeliveryOrder: Boolean = false,
        deliveryPolicy: DeliveryChargePolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L),
        deliveryOverridePaise: Long? = null,
        deliveryOverrideReason: String = "",
        isOwnerOrAdminOverrideAllowed: Boolean = false,
        chargeSource: String = "",
        lockedDeliveryChargePaise: Long? = null,
        lockedFreeDeliveryApplied: Boolean = false,
        orderItemsSubtotalPaiseForExpectedCheck: Long? = null,
        webChargeMismatchChoice: WebChargeMismatchChoice = WebChargeMismatchChoice.USE_WEB_LOCKED
    ): OrderPricingBreakdown {
        val safeSubtotal = subtotalPaise.coerceAtLeast(0L)
        val safeCost = totalCostPaise.coerceAtLeast(0L)
        val safeMaxPct = maxDiscountWithoutApprovalPct.coerceIn(0, 100)

        var discountPaise = 0L
        var inputVal = 0L
        var wasCapped = false

        when (discountType) {
            BillDiscountType.AMOUNT -> {
                val parsedPaise = parseNonNegativeRupeesToPaise(rawDiscountInput)
                if (parsedPaise != null && parsedPaise > 0L) {
                    if (parsedPaise > safeSubtotal) {
                        discountPaise = safeSubtotal
                        inputVal = safeSubtotal
                        wasCapped = true
                    } else {
                        discountPaise = parsedPaise
                        inputVal = parsedPaise
                    }
                }
            }
            BillDiscountType.PERCENT -> {
                val parsedBps = parseNonNegativePercentToBps(rawDiscountInput)
                if (parsedBps != null && parsedBps > 0L) {
                    val effectiveBps = if (parsedBps > 10_000L) {
                        wasCapped = true
                        10_000L
                    } else {
                        parsedBps
                    }
                    inputVal = effectiveBps
                    discountPaise = ((safeSubtotal * effectiveBps) + 5_000L) / 10_000L
                    discountPaise = discountPaise.coerceIn(0L, safeSubtotal)
                }
            }
        }

        val itemTotalAfterDiscount = (safeSubtotal - discountPaise).coerceAtLeast(0L)

        // Delivery charge:
        // - For online orders with chargeSource == "web", honor the LOCKED deliveryChargePaise
        //   from the order and NEVER recompute free-delivery after counter discounts.
        //   Also recompute expected charge against order items subtotal to detect mismatches.
        // - For non-web / legacy orders, evaluate policy against item total AFTER discount.
        val policyCharge = deliveryPolicy.chargePaise.coerceAtLeast(0L)
        val policyThreshold = deliveryPolicy.freeAbovePaise.coerceAtLeast(0L)
        val isWebLocked = chargeSource.trim().equals("web", ignoreCase = true) && lockedDeliveryChargePaise != null

        val webLockedChargePaise = if (isWebLocked) lockedDeliveryChargePaise!!.coerceAtLeast(0L) else 0L
        val expectedCheckSubtotal = (orderItemsSubtotalPaiseForExpectedCheck ?: safeSubtotal).coerceAtLeast(0L)
        val expectedDeliveryChargePaise = computeExpectedOrderDeliveryChargePaise(
            orderItemsSubtotalPaise = expectedCheckSubtotal,
            isDeliveryOrder = isDeliveryOrder,
            policy = deliveryPolicy
        )
        val hasWebChargeMismatch = isWebLocked && webLockedChargePaise != expectedDeliveryChargePaise
        val effectiveMismatchChoice = if (hasWebChargeMismatch && isOwnerOrAdminOverrideAllowed) {
            webChargeMismatchChoice
        } else {
            WebChargeMismatchChoice.USE_WEB_LOCKED
        }

        val deliveryApplicable = isDeliveryOrder && deliveryPolicy.enabled
        val isFreeDeliveryAuto: Boolean
        val autoDeliveryCharge: Long
        val amountNeededForFreeDelivery: Long

        if (isWebLocked) {
            autoDeliveryCharge = if (hasWebChargeMismatch && effectiveMismatchChoice == WebChargeMismatchChoice.USE_EXPECTED_SETTINGS) {
                expectedDeliveryChargePaise
            } else {
                webLockedChargePaise
            }
            isFreeDeliveryAuto = isDeliveryOrder &&
                autoDeliveryCharge == 0L &&
                (lockedFreeDeliveryApplied || (deliveryPolicy.enabled && expectedDeliveryChargePaise == 0L && policyThreshold > 0L && expectedCheckSubtotal >= policyThreshold))
            amountNeededForFreeDelivery = 0L
        } else {
            isFreeDeliveryAuto = deliveryApplicable &&
                policyThreshold > 0L &&
                itemTotalAfterDiscount >= policyThreshold
            autoDeliveryCharge = when {
                !deliveryApplicable -> 0L
                isFreeDeliveryAuto -> 0L
                else -> policyCharge
            }
            amountNeededForFreeDelivery = if (deliveryApplicable && policyThreshold > 0L && !isFreeDeliveryAuto) {
                (policyThreshold - itemTotalAfterDiscount).coerceAtLeast(0L)
            } else {
                0L
            }
        }

        val canOverrideDelivery = isDeliveryOrder || (isWebLocked && webLockedChargePaise > 0L)
        val hasRequestedOverride = canOverrideDelivery && deliveryOverridePaise != null
        val overrideBlocked = hasRequestedOverride && !isOwnerOrAdminOverrideAllowed
        val isOverridden = hasRequestedOverride && isOwnerOrAdminOverrideAllowed
        val effectiveDeliveryCharge = when {
            isOverridden -> deliveryOverridePaise!!.coerceAtLeast(0L)
            isWebLocked -> autoDeliveryCharge
            !isDeliveryOrder -> 0L
            else -> autoDeliveryCharge
        }

        val amountBeforeRoundOff = (itemTotalAfterDiscount + effectiveDeliveryCharge).coerceAtLeast(0L)
        val roundOff = computeRoundOffPaise(amountBeforeRoundOff, roundOffMode)
        val payable = (amountBeforeRoundOff + roundOff).coerceAtLeast(0L)

        // Exact integer cross-multiplication: discountPaise / subtotalPaise > safeMaxPct / 100
        val requiresDiscountApproval = safeSubtotal > 0L &&
            discountPaise > 0L &&
            (discountPaise * 100L > safeSubtotal * safeMaxPct.toLong())

        // Exclude delivery income from product revenue when checking below-cost loss.
        val productNetAfterRoundOff = (payable - effectiveDeliveryCharge).coerceAtLeast(0L)
        val isBelowCost = safeCost > 0L && productNetAfterRoundOff < safeCost
        val lossPaise = if (isBelowCost) safeCost - productNetAfterRoundOff else 0L

        val computedDiscountPct = if (safeSubtotal > 0L && discountPaise > 0L) {
            BigDecimal.valueOf(discountPaise)
                .multiply(BigDecimal.valueOf(100L))
                .divide(BigDecimal.valueOf(safeSubtotal), 2, RoundingMode.HALF_UP)
                .toDouble()
        } else {
            0.0
        }

        return OrderPricingBreakdown(
            subtotalPaise = safeSubtotal,
            discountType = discountType,
            discountInputValuePaiseOrBps = inputVal,
            discountPaise = discountPaise,
            discountWasCapped = wasCapped,
            amountBeforeRoundOffPaise = amountBeforeRoundOff,
            roundOffMode = roundOffMode,
            roundOffPaise = roundOff,
            payablePaise = payable,
            totalCostPaise = safeCost,
            isBelowCost = isBelowCost,
            lossPaise = lossPaise,
            maxDiscountWithoutApprovalPct = safeMaxPct,
            requiresDiscountApproval = requiresDiscountApproval,
            itemTotalAfterDiscountPaise = itemTotalAfterDiscount,
            isDeliveryOrder = isDeliveryOrder,
            deliveryChargeEnabled = deliveryPolicy.enabled,
            autoDeliveryChargePaise = autoDeliveryCharge,
            deliveryChargePaise = effectiveDeliveryCharge,
            isFreeDeliveryApplied = isFreeDeliveryAuto && !isOverridden,
            freeDeliveryThresholdPaise = policyThreshold,
            amountNeededForFreeDeliveryPaise = amountNeededForFreeDelivery,
            isDeliveryChargeOverridden = isOverridden,
            deliveryChargeOverrideReason = if (isOverridden) deliveryOverrideReason.trim() else "",
            deliveryOverrideBlockedForStaff = overrideBlocked,
            isWebChargeLocked = isWebLocked,
            webLockedDeliveryChargePaise = webLockedChargePaise,
            expectedDeliveryChargePaise = expectedDeliveryChargePaise,
            hasWebChargeMismatch = hasWebChargeMismatch,
            webChargeMismatchChoice = effectiveMismatchChoice,
            discountPercent = computedDiscountPct
        )
    }

    /**
     * Checks all items in [order] against live [productMap] and returns any stock shortages
     * (including cumulative requests for the same product across multiple lines).
     */
    fun findStockShortages(
        order: OnlineOrder,
        productMap: Map<String, Product>
    ): List<OrderStockShortage> {
        val cumulativeByProduct = linkedMapOf<String, Double>()
        for (item in order.items) {
            val prod = productMap[item.productId] ?: continue
            val factor = PosCartLogic.toBaseMultiplier(prod, item.unitType)
            val baseQty = item.quantity.coerceAtLeast(0.0) * factor
            cumulativeByProduct[prod.id] = (cumulativeByProduct[prod.id] ?: 0.0) + baseQty
        }

        val shortages = mutableListOf<OrderStockShortage>()
        val seenProductIds = hashSetOf<String>()

        for (item in order.items) {
            val prod = productMap[item.productId]
            if (prod == null) {
                shortages.add(
                    OrderStockShortage(
                        productId = item.productId,
                        productName = item.nameEn.ifBlank { item.nameBn }.ifBlank { "Item" },
                        unitType = item.unitType,
                        baseUnitType = item.unitType.ifBlank { "unit" },
                        requestedBaseQty = item.quantity.coerceAtLeast(0.0),
                        availableBaseStock = 0.0,
                        isMissingProduct = true
                    )
                )
            } else if (seenProductIds.add(prod.id)) {
                val neededBase = PosCartLogic.roundClean(cumulativeByProduct[prod.id] ?: 0.0, 3)
                val availableBase = prod.currentStock.coerceAtLeast(0.0)
                if (neededBase > availableBase + STOCK_EPSILON) {
                    shortages.add(
                        OrderStockShortage(
                            productId = prod.id,
                            productName = prod.nameEn.ifBlank { item.nameEn }.ifBlank { prod.nameBn },
                            unitType = item.unitType,
                            baseUnitType = prod.unitType.ifBlank { "unit" },
                            requestedBaseQty = neededBase,
                            availableBaseStock = availableBase,
                            isMissingProduct = false
                        )
                    )
                }
            }
        }
        return shortages
    }

    /**
     * Evaluates payment settlement, cash change/shortfall, excess cash adjustment to Khata due,
     * UPI confirmation, Credit/Split Khata customer & over-limit protection, and owner approval gates.
     * Reuses [PosCreditSaleLogic] semantics for partial/split Khata settlement.
     */
    fun evaluateSettlement(
        pricing: OrderPricingBreakdown,
        paymentChoice: OrderPaymentChoice?,
        selectedCustomer: Customer?,
        cashReceivedInput: String = "",
        putCashShortfallOnKhata: Boolean = false,
        splitUpfrontMethod: SplitUpfrontMethod = SplitUpfrontMethod.CASH,
        splitUpfrontInput: String = "",
        excessCashAction: ExcessCashAction = ExcessCashAction.RETURN_CHANGE,
        upiReceivedConfirmed: Boolean = false,
        upiVpaConfigured: Boolean = true,
        isDiscountApproved: Boolean = false,
        isBelowCostOverrideApproved: Boolean = false,
        isCreditLimitOverrideApproved: Boolean = false
    ): OrderSettlementEvaluation {
        val payable = pricing.payablePaise.coerceAtLeast(0L)
        val prevDuePaise = selectedCustomer?.let { rupeesToPaise(it.balance).coerceAtLeast(0L) } ?: 0L
        val creditLimitPaise = selectedCustomer?.let { rupeesToPaise(it.creditLimit).coerceAtLeast(0L) } ?: 0L

        val reasons = mutableListOf<String>()
        if (paymentChoice == null) {
            reasons.add("Select a payment method")
        }
        if (pricing.requiresDiscountApproval && !isDiscountApproved) {
            reasons.add("Owner/Admin approval required for discount above ${pricing.maxDiscountWithoutApprovalPct}%")
        }
        if (pricing.isBelowCost && !isBelowCostOverrideApproved) {
            reasons.add("Payable is below total item cost — Owner/Admin override required")
        }

        var effectiveStorageMode = ""
        var receivedPaise = 0L
        var appliedToBillPaise = 0L
        var dueToKhataPaise = 0L
        var excessPaise = 0L
        var changeToReturnPaise = 0L
        var adjustToDuePaise = 0L
        var maxAdjustableToDuePaise = 0L
        var shortfallPaise = 0L
        var canOfferPutRestOnKhata = false
        var needsCustomer = false
        var needsUpiConfirm = false
        var upiQrAmountPaise = 0L

        when (paymentChoice) {
            null -> Unit

            OrderPaymentChoice.Cash -> {
                effectiveStorageMode = PosCreditSaleLogic.PAYMENT_MODE_CASH
                val parsedCash = parseNonNegativeRupeesToPaise(cashReceivedInput)
                if (parsedCash == null) {
                    reasons.add("Enter cash amount received")
                } else {
                    receivedPaise = parsedCash
                    if (receivedPaise < payable) {
                        shortfallPaise = payable - receivedPaise
                        canOfferPutRestOnKhata = shortfallPaise > 0L
                        if (putCashShortfallOnKhata) {
                            appliedToBillPaise = receivedPaise
                            dueToKhataPaise = shortfallPaise
                            needsCustomer = true
                            // Reuse PosCreditSaleLogic invariant: if paidNow == 0, storage mode is CREDIT
                            if (receivedPaise == 0L) {
                                effectiveStorageMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT
                            }
                        } else {
                            appliedToBillPaise = receivedPaise
                            reasons.add("Received cash is ${formatPaiseRupee(shortfallPaise)} short of payable")
                        }
                    } else {
                        appliedToBillPaise = payable
                        excessPaise = (receivedPaise - payable).coerceAtLeast(0L)
                        maxAdjustableToDuePaise = if (selectedCustomer != null && prevDuePaise > 0L) {
                            minOf(excessPaise, prevDuePaise)
                        } else {
                            0L
                        }
                        if (excessPaise > 0L &&
                            excessCashAction == ExcessCashAction.ADJUST_TO_DUE &&
                            maxAdjustableToDuePaise > 0L
                        ) {
                            adjustToDuePaise = maxAdjustableToDuePaise
                            changeToReturnPaise = excessPaise - adjustToDuePaise
                        } else {
                            adjustToDuePaise = 0L
                            changeToReturnPaise = excessPaise
                        }
                    }
                }
            }

            OrderPaymentChoice.Upi -> {
                effectiveStorageMode = PosCreditSaleLogic.PAYMENT_MODE_UPI
                receivedPaise = payable
                appliedToBillPaise = payable
                upiQrAmountPaise = payable
                needsUpiConfirm = true
                if (!upiVpaConfigured && payable > 0L) {
                    // Still allow manual UPI verification if user received via another QR, or tick checkbox
                }
                if (!upiReceivedConfirmed) {
                    reasons.add("Tick 'I received the payment' to confirm UPI")
                }
            }

            OrderPaymentChoice.Credit -> {
                effectiveStorageMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT
                receivedPaise = 0L
                appliedToBillPaise = 0L
                dueToKhataPaise = payable
                needsCustomer = true
            }

            OrderPaymentChoice.Split -> {
                // Reuse existing split-payment calculation semantics from PosCreditSaleLogic
                val parsedUpfront = parseNonNegativeRupeesToPaise(splitUpfrontInput)
                effectiveStorageMode = splitUpfrontMethod.storageKey
                needsCustomer = true
                if (parsedUpfront == null || parsedUpfront <= 0L) {
                    reasons.add("Enter upfront payment amount")
                } else {
                    val resolvedPos = PosCreditSaleLogic.resolvePaymentAmounts(
                        paymentMode = splitUpfrontMethod.storageKey,
                        rawReceivedInput = formatPaisePlain(parsedUpfront),
                        netPayable = paiseToRupees(payable)
                    )
                    receivedPaise = parsedUpfront
                    appliedToBillPaise = minOf(parsedUpfront, payable)
                    dueToKhataPaise = (payable - appliedToBillPaise).coerceAtLeast(0L)
                    // Cross-check with PosCreditSaleLogic resolved mode
                    effectiveStorageMode = resolvedPos.effectivePaymentMode
                    if (dueToKhataPaise == 0L) {
                        excessPaise = (parsedUpfront - payable).coerceAtLeast(0L)
                        maxAdjustableToDuePaise = if (selectedCustomer != null && prevDuePaise > 0L) {
                            minOf(excessPaise, prevDuePaise)
                        } else {
                            0L
                        }
                        if (excessPaise > 0L &&
                            excessCashAction == ExcessCashAction.ADJUST_TO_DUE &&
                            maxAdjustableToDuePaise > 0L
                        ) {
                            adjustToDuePaise = maxAdjustableToDuePaise
                            changeToReturnPaise = excessPaise - adjustToDuePaise
                        } else {
                            changeToReturnPaise = excessPaise
                        }
                    }
                    if (splitUpfrontMethod == SplitUpfrontMethod.UPI && appliedToBillPaise > 0L) {
                        upiQrAmountPaise = appliedToBillPaise
                        needsUpiConfirm = true
                        if (!upiReceivedConfirmed) {
                            reasons.add("Tick 'I received the payment' to confirm split UPI portion")
                        }
                    }
                }
            }

            is OrderPaymentChoice.Custom -> {
                effectiveStorageMode = PaymentModeRegistry.canonicalStorageKey(paymentChoice.storageKey)
                receivedPaise = payable
                appliedToBillPaise = payable
            }
        }

        if (needsCustomer && selectedCustomer == null) {
            reasons.add(PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN)
        }

        val projectedDuePaise = (prevDuePaise + dueToKhataPaise - adjustToDuePaise).coerceAtLeast(0L)
        val overLimitByPaise = if (dueToKhataPaise > 0L &&
            selectedCustomer != null &&
            creditLimitPaise > 0L &&
            projectedDuePaise > creditLimitPaise
        ) {
            projectedDuePaise - creditLimitPaise
        } else {
            0L
        }
        val isOverLimit = overLimitByPaise > 0L
        if (isOverLimit && !isCreditLimitOverrideApproved) {
            reasons.add("Credit limit exceeded by ${formatPaiseRupee(overLimitByPaise)} — Owner approval required")
        }

        return OrderSettlementEvaluation(
            paymentChoice = paymentChoice,
            effectiveStoragePaymentMode = effectiveStorageMode,
            receivedCashOrUpiPaise = receivedPaise,
            appliedToBillPaise = appliedToBillPaise,
            dueToKhataPaise = dueToKhataPaise,
            excessPaise = excessPaise,
            changeToReturnPaise = changeToReturnPaise,
            adjustToDuePaise = adjustToDuePaise,
            maxAdjustableToDuePaise = maxAdjustableToDuePaise,
            shortfallPaise = shortfallPaise,
            canOfferPutRestOnKhata = canOfferPutRestOnKhata,
            customerPreviousDuePaise = prevDuePaise,
            customerCreditLimitPaise = creditLimitPaise,
            customerProjectedDuePaise = projectedDuePaise,
            isOverCreditLimit = isOverLimit,
            overCreditLimitByPaise = overLimitByPaise,
            needsCustomer = needsCustomer,
            needsUpiConfirmation = needsUpiConfirm,
            upiQrAmountPaise = upiQrAmountPaise,
            blockingReasons = reasons
        )
    }

    /**
     * Converts flat or percent discount value when switching between ₹ Flat and % tabs,
     * keeping all calculations in exact paise/bps.
     */
    fun convertDiscountInputOnModeSwitch(
        currentInput: String,
        fromType: BillDiscountType,
        toType: BillDiscountType,
        subtotalPaise: Long
    ): String {
        if (fromType == toType || subtotalPaise <= 0L) return currentInput
        return when (fromType) {
            BillDiscountType.AMOUNT -> {
                val paise = parseNonNegativeRupeesToPaise(currentInput) ?: return ""
                val capped = paise.coerceIn(0L, subtotalPaise)
                val bps = ((capped * 10_000L) + (subtotalPaise / 2L)) / subtotalPaise
                formatCleanDecimalFromHundredths(bps.coerceIn(0L, 10_000L))
            }
            BillDiscountType.PERCENT -> {
                val bps = parseNonNegativePercentToBps(currentInput) ?: return ""
                val cappedBps = bps.coerceIn(0L, 10_000L)
                val paise = ((subtotalPaise * cappedBps) + 5_000L) / 10_000L
                formatCleanDecimalFromHundredths(paise.coerceIn(0L, subtotalPaise))
            }
        }
    }

    private fun formatCleanDecimalFromHundredths(hundredths: Long): String {
        if (hundredths <= 0L) return ""
        val whole = hundredths / 100L
        val frac = hundredths % 100L
        return when {
            frac == 0L -> whole.toString()
            frac % 10L == 0L -> "$whole.${frac / 10L}"
            else -> "$whole.${frac.toString().padStart(2, '0')}"
        }
    }
}
