package com.example.util

import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.Product
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Editable row model inside the Review & Accept Order popup's Edit Order mode.
 */
data class EditableOrderLine(
    val lineId: String,
    val item: OnlineOrderItem,
    val qtyInput: String,
    val isLooseUnit: Boolean
) {
    val parsedQuantity: Double?
        get() {
            val clean = qtyInput.trim()
            if (clean.isEmpty() || clean == ".") return null
            val value = clean.toDoubleOrNull() ?: return null
            return if (value.isFinite()) value else null
        }
}

/**
 * Computed live summary & validation state while editing a pending online order.
 */
data class OnlineOrderEditEvaluation(
    val lines: List<EditableOrderLine>,
    val computedItems: List<OnlineOrderItem>,
    val itemsSubtotalPaise: Long,
    val discountPaise: Long,
    val deliveryChargePaise: Long,
    val freeDeliveryApplied: Boolean,
    val freeDeliveryThresholdPaise: Long,
    val lostFreeDelivery: Boolean,
    val roundOffPaise: Long,
    val totalPaise: Long,
    val originalTotalPaise: Long,
    val stockExceededLineIds: Set<String>,
    val invalidQtyLineIds: Set<String>,
    val lineMaxAllowedQty: Map<String, Double>,
    val isEmpty: Boolean
) {
    val canSave: Boolean
        get() = !isEmpty && invalidQtyLineIds.isEmpty() && stockExceededLineIds.isEmpty()

    fun blockingReason(isBn: Boolean): String? = when {
        isEmpty -> if (isBn) {
            "খালি অর্ডার সেভ করা যাবে না। তার বদলে বাতিল (Reject) করুন।"
        } else {
            "Cannot save an empty order. Use Reject instead."
        }
        invalidQtyLineIds.isNotEmpty() -> if (isBn) {
            "সঠিক পরিমাণ লিখুন (০-এর বেশি হতে হবে)।"
        } else {
            "Enter a valid quantity greater than 0."
        }
        stockExceededLineIds.isNotEmpty() -> if (isBn) {
            "স্টকের চেয়ে বেশি পরিমাণ দেওয়া হয়েছে।"
        } else {
            "One or more items exceed available stock."
        }
        else -> null
    }
}

/**
 * Pure Kotlin helper for editing pending online orders before acceptance:
 * - Detects loose weight/volume units (kg, gm, liter, ml) for direct decimal typing
 * - Locks original per-unit price while recalculating line subtotals and totals in integer paise
 * - Enforces cumulative stock limits (respecting pack multipliers) and forbids empty orders
 * - Recalculates delivery fee & nearest-rupee round-off using the store's delivery policy
 * - Snapshots original items & total strictly once on the first edit
 */
object OnlineOrderEditHelper {

    const val MAX_EDITED_NOTE_LENGTH = 200
    private const val STOCK_EPSILON = 1e-6

    private val LOOSE_UNITS = setOf(
        "kg", "kgs", "kilogram", "kilograms",
        "g", "gm", "gms", "gram", "grams",
        "l", "ltr", "ltrs", "liter", "liters", "litre", "litres",
        "ml", "milliliter", "milliliters", "millilitre", "millilitres"
    )

    private val SMALL_LOOSE_UNITS = setOf(
        "g", "gm", "gms", "gram", "grams",
        "ml", "milliliter", "milliliters", "millilitre", "millilitres"
    )

    fun isLooseWeightOrVolumeUnit(unitType: String): Boolean {
        val norm = unitType.trim().lowercase(Locale.ROOT)
        return norm in LOOSE_UNITS
    }

    fun stepSizeForUnit(unitType: String): Double {
        val norm = unitType.trim().lowercase(Locale.ROOT)
        return when {
            norm in SMALL_LOOSE_UNITS -> 50.0
            norm in LOOSE_UNITS -> 0.25
            else -> 1.0
        }
    }

    fun formatEditableQty(value: Double, isLoose: Boolean): String {
        val safe = if (value.isFinite() && value > 0.0) value else 0.0
        return if (isLoose) {
            PosCartLogic.formatCleanNumber(PosCartLogic.roundClean(safe, 3))
        } else {
            val rounded = Math.round(safe).coerceAtLeast(0L)
            rounded.toString()
        }
    }

    fun sanitizeQtyInput(raw: String, isLoose: Boolean): String {
        if (isLoose) {
            var seenDot = false
            val sb = StringBuilder()
            var decimals = 0
            for (ch in raw) {
                if (ch.isDigit()) {
                    if (seenDot) {
                        if (decimals >= 3) continue
                        decimals++
                    }
                    sb.append(ch)
                } else if (ch == '.' && !seenDot) {
                    seenDot = true
                    sb.append(ch)
                }
            }
            return sb.toString()
        }
        return raw.filter { it.isDigit() }
    }

    fun createInitialDraftLines(order: OnlineOrder): List<EditableOrderLine> =
        order.items.mapIndexed { index, item ->
            val loose = isLooseWeightOrVolumeUnit(item.unitType)
            EditableOrderLine(
                lineId = "${index}_${item.productId}_${item.unitType}",
                item = item,
                qtyInput = formatEditableQty(item.quantity, loose),
                isLooseUnit = loose
            )
        }

    fun computeLineSubtotalPaise(unitPrice: Double, quantity: Double): Long {
        if (!unitPrice.isFinite() || !quantity.isFinite() || unitPrice <= 0.0 || quantity <= 0.0) {
            return 0L
        }
        return BigDecimal.valueOf(unitPrice)
            .multiply(BigDecimal.valueOf(quantity))
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
            .coerceAtLeast(0L)
    }

    fun stepLineQuantity(
        line: EditableOrderLine,
        deltaSteps: Int,
        maxAllowedQty: Double?
    ): EditableOrderLine {
        val step = stepSizeForUnit(line.item.unitType)
        val current = line.parsedQuantity ?: 0.0
        val rawNext = if (line.isLooseUnit) {
            PosCartLogic.roundClean(current + (step * deltaSteps), 3)
        } else {
            Math.round(current + (step * deltaSteps)).toDouble()
        }
        val minQty = if (line.isLooseUnit) 0.05 else 1.0
        val bounded = if (deltaSteps > 0 && maxAllowedQty != null && maxAllowedQty.isFinite()) {
            val maxClean = if (line.isLooseUnit) {
                PosCartLogic.roundClean(maxAllowedQty, 3)
            } else {
                kotlin.math.floor(maxAllowedQty + STOCK_EPSILON)
            }
            rawNext.coerceAtMost(maxClean.coerceAtLeast(0.0))
        } else {
            rawNext
        }
        val finalQty = if (bounded < minQty) {
            if (current >= minQty && deltaSteps < 0) minQty else bounded.coerceAtLeast(0.0)
        } else {
            bounded
        }
        return line.copy(qtyInput = formatEditableQty(finalQty, line.isLooseUnit))
    }

    fun evaluateDraft(
        order: OnlineOrder,
        lines: List<EditableOrderLine>,
        productMap: Map<String, Product>,
        deliveryPolicy: DeliveryChargePolicy
    ): OnlineOrderEditEvaluation {
        val originalTotalPaise = when {
            order.editedByStore && order.originalTotalPaise > 0L -> order.originalTotalPaise
            order.editedByStore && order.originalTotalAmount > 0.0 -> CompleteOrderCheckoutLogic.rupeesToPaise(order.originalTotalAmount)
            order.totalPaise > 0L -> order.totalPaise
            else -> CompleteOrderCheckoutLogic.rupeesToPaise(order.effectiveFinalTotal)
        }

        val invalidIds = linkedSetOf<String>()
        val stockExceededIds = linkedSetOf<String>()
        val cumulativeBaseNeeded = mutableMapOf<String, Double>()
        val lineMeta = mutableListOf<Triple<EditableOrderLine, Double, Double>>() // line, qty, baseFactor

        for (line in lines) {
            val qty = line.parsedQuantity
            if (qty == null || qty <= 0.0) {
                invalidIds.add(line.lineId)
                lineMeta.add(Triple(line, 0.0, 1.0))
                continue
            }
            val prod = productMap[line.item.productId]
            val factor = if (prod != null) PosCartLogic.toBaseMultiplier(prod, line.item.unitType) else 1.0
            val baseNeeded = PosCartLogic.roundClean(qty * factor, 3)
            if (prod != null) {
                cumulativeBaseNeeded[prod.id] = PosCartLogic.roundClean(
                    (cumulativeBaseNeeded[prod.id] ?: 0.0) + baseNeeded,
                    3
                )
            }
            lineMeta.add(Triple(line, qty, factor))
        }

        val lineMaxAllowed = mutableMapOf<String, Double>()
        val computedItems = mutableListOf<OnlineOrderItem>()
        var itemsSubtotalPaise = 0L

        for ((line, qty, factor) in lineMeta) {
            val prod = productMap[line.item.productId]
            if (prod == null) {
                stockExceededIds.add(line.lineId)
                lineMaxAllowed[line.lineId] = 0.0
            } else {
                val availBase = prod.currentStock.coerceAtLeast(0.0)
                val otherBase = PosCartLogic.roundClean(
                    ((cumulativeBaseNeeded[prod.id] ?: 0.0) - (qty * factor)).coerceAtLeast(0.0),
                    3
                )
                val remainingBaseForLine = (availBase - otherBase).coerceAtLeast(0.0)
                val maxUnitQty = if (factor > 0.0) remainingBaseForLine / factor else 0.0
                val roundedMax = if (line.isLooseUnit) {
                    PosCartLogic.roundClean(maxUnitQty, 3)
                } else {
                    kotlin.math.floor(maxUnitQty + STOCK_EPSILON).coerceAtLeast(0.0)
                }
                lineMaxAllowed[line.lineId] = roundedMax

                val totalNeededForProd = cumulativeBaseNeeded[prod.id] ?: 0.0
                if (availBase <= STOCK_EPSILON || totalNeededForProd > availBase + STOCK_EPSILON) {
                    stockExceededIds.add(line.lineId)
                }
            }

            val linePaise = computeLineSubtotalPaise(line.item.unitPrice, qty)
            itemsSubtotalPaise += linePaise
            computedItems.add(
                line.item.copy(
                    quantity = qty,
                    subtotal = linePaise / 100.0
                )
            )
        }

        val existingDiscountPaise = CompleteOrderCheckoutLogic.rupeesToPaise(order.discountAmount)
            .coerceAtMost(itemsSubtotalPaise)
        val subtotalAfterDiscountPaise = (itemsSubtotalPaise - existingDiscountPaise).coerceAtLeast(0L)

        // Effective delivery threshold: prefer the order's threshold snapshot when present so editing
        // honours the free-delivery rule active at checkout; otherwise fall back to store policy.
        val effectiveThresholdPaise = when {
            order.freeDeliveryThresholdPaise > 0L -> order.freeDeliveryThresholdPaise
            else -> deliveryPolicy.freeAbovePaise.coerceAtLeast(0L)
        }
        val effectiveChargeBasePaise = when {
            deliveryPolicy.enabled && deliveryPolicy.chargePaise > 0L -> deliveryPolicy.chargePaise
            order.deliveryChargePaise > 0L -> order.deliveryChargePaise
            else -> 0L
        }
        val effectivePolicy = DeliveryChargePolicy(
            enabled = order.isDeliveryOrder && effectiveChargeBasePaise > 0L,
            chargePaise = effectiveChargeBasePaise,
            freeAbovePaise = effectiveThresholdPaise
        )

        val recalculatedDeliveryPaise = if (lines.isEmpty()) {
            0L
        } else {
            CompleteOrderCheckoutLogic.computeExpectedOrderDeliveryChargePaise(
                orderItemsSubtotalPaise = subtotalAfterDiscountPaise,
                isDeliveryOrder = order.isDeliveryOrder,
                policy = effectivePolicy
            )
        }
        val freeDeliveryApplied = order.isDeliveryOrder &&
            effectivePolicy.enabled &&
            subtotalAfterDiscountPaise > 0L &&
            effectiveThresholdPaise > 0L &&
            recalculatedDeliveryPaise == 0L
        val lostFreeDelivery = order.freeDeliveryApplied && recalculatedDeliveryPaise > 0L

        val beforeRoundOffPaise = subtotalAfterDiscountPaise + recalculatedDeliveryPaise
        val roundOffPaise = if (lines.isEmpty()) {
            0L
        } else {
            CompleteOrderCheckoutLogic.computeRoundOffPaise(
                amountBeforeRoundOffPaise = beforeRoundOffPaise,
                mode = OrderRoundOffMode.NEAREST_1
            )
        }
        val totalPaise = (beforeRoundOffPaise + roundOffPaise).coerceAtLeast(0L)

        return OnlineOrderEditEvaluation(
            lines = lines,
            computedItems = computedItems,
            itemsSubtotalPaise = itemsSubtotalPaise,
            discountPaise = existingDiscountPaise,
            deliveryChargePaise = recalculatedDeliveryPaise,
            freeDeliveryApplied = freeDeliveryApplied,
            freeDeliveryThresholdPaise = if (effectivePolicy.enabled) effectiveThresholdPaise else 0L,
            lostFreeDelivery = lostFreeDelivery,
            roundOffPaise = roundOffPaise,
            totalPaise = totalPaise,
            originalTotalPaise = originalTotalPaise,
            stockExceededLineIds = stockExceededIds,
            invalidQtyLineIds = invalidIds,
            lineMaxAllowedQty = lineMaxAllowed,
            isEmpty = lines.isEmpty()
        )
    }

    fun buildEditedOrder(
        originalOrder: OnlineOrder,
        evaluation: OnlineOrderEditEvaluation,
        editedNote: String,
        nowMs: Long = System.currentTimeMillis()
    ): OnlineOrder {
        val cleanNote = editedNote.trim().take(MAX_EDITED_NOTE_LENGTH)
        val preservedOriginalItems = if (originalOrder.editedByStore && originalOrder.originalItems.isNotEmpty()) {
            originalOrder.originalItems
        } else {
            originalOrder.items
        }
        val preservedOriginalTotalAmount = if (originalOrder.editedByStore && originalOrder.originalTotalAmount > 0.0) {
            originalOrder.originalTotalAmount
        } else {
            originalOrder.totalAmount
        }
        val preservedOriginalTotalPaise = if (originalOrder.editedByStore && originalOrder.originalTotalPaise > 0L) {
            originalOrder.originalTotalPaise
        } else {
            evaluation.originalTotalPaise
        }

        return originalOrder.copy(
            items = evaluation.computedItems,
            totalAmount = evaluation.itemsSubtotalPaise / 100.0,
            itemsSubtotalPaise = evaluation.itemsSubtotalPaise,
            discountAmount = evaluation.discountPaise / 100.0,
            deliveryChargePaise = evaluation.deliveryChargePaise,
            freeDeliveryApplied = evaluation.freeDeliveryApplied,
            freeDeliveryThresholdPaise = evaluation.freeDeliveryThresholdPaise,
            roundOffPaise = evaluation.roundOffPaise,
            totalPaise = evaluation.totalPaise,
            finalTotal = evaluation.totalPaise / 100.0,
            chargeLockedAt = nowMs,
            updatedAt = nowMs,
            editedByStore = true,
            editedAt = nowMs,
            editedNote = cleanNote,
            originalItems = preservedOriginalItems,
            originalTotalAmount = preservedOriginalTotalAmount,
            originalTotalPaise = preservedOriginalTotalPaise
        )
    }

    fun itemsToFirestoreList(items: List<OnlineOrderItem>): List<Map<String, Any>> =
        items.map { item ->
            mapOf(
                "productId" to item.productId,
                "nameEn" to item.nameEn,
                "nameBn" to item.nameBn,
                "quantity" to item.quantity,
                "unitType" to item.unitType,
                "unitPrice" to item.unitPrice,
                "subtotal" to item.subtotal
            )
        }

    fun buildOrderEditFirestoreUpdates(updatedOrder: OnlineOrder): Map<String, Any> = mapOf(
        "items" to itemsToFirestoreList(updatedOrder.items),
        "totalAmount" to updatedOrder.totalAmount,
        "itemsSubtotalPaise" to updatedOrder.itemsSubtotalPaise,
        "discountAmount" to updatedOrder.discountAmount,
        "deliveryChargePaise" to updatedOrder.deliveryChargePaise,
        "freeDeliveryApplied" to updatedOrder.freeDeliveryApplied,
        "freeDeliveryThresholdPaise" to updatedOrder.freeDeliveryThresholdPaise,
        "roundOffPaise" to updatedOrder.roundOffPaise,
        "totalPaise" to updatedOrder.totalPaise,
        "finalTotal" to updatedOrder.finalTotal,
        "chargeLockedAt" to updatedOrder.chargeLockedAt,
        "updatedAt" to updatedOrder.updatedAt,
        "editedByStore" to true,
        "editedAt" to updatedOrder.editedAt,
        "editedNote" to updatedOrder.editedNote,
        "originalItems" to itemsToFirestoreList(updatedOrder.originalItems),
        "originalTotalAmount" to updatedOrder.originalTotalAmount,
        "originalTotalPaise" to updatedOrder.originalTotalPaise
    )

    fun buildOrderRefEditFirestoreUpdates(updatedOrder: OnlineOrder): Map<String, Any> = mapOf(
        "items" to itemsToFirestoreList(updatedOrder.items),
        "itemCount" to updatedOrder.items.size,
        "totalAmount" to updatedOrder.totalAmount,
        "itemsSubtotalPaise" to updatedOrder.itemsSubtotalPaise,
        "discountAmount" to updatedOrder.discountAmount,
        "discountPaise" to CompleteOrderCheckoutLogic.rupeesToPaise(updatedOrder.discountAmount),
        "deliveryChargePaise" to updatedOrder.deliveryChargePaise,
        "freeDeliveryApplied" to updatedOrder.freeDeliveryApplied,
        "freeDeliveryThresholdPaise" to updatedOrder.freeDeliveryThresholdPaise,
        "roundOffPaise" to updatedOrder.roundOffPaise,
        "totalPaise" to updatedOrder.totalPaise,
        "finalTotal" to updatedOrder.finalTotal,
        "chargeLockedAt" to updatedOrder.chargeLockedAt,
        "updatedAt" to updatedOrder.updatedAt,
        "editedByStore" to true,
        "editedAt" to updatedOrder.editedAt,
        "editedNote" to updatedOrder.editedNote,
        "originalTotalAmount" to updatedOrder.originalTotalAmount,
        "originalTotalPaise" to updatedOrder.originalTotalPaise
    )
}
