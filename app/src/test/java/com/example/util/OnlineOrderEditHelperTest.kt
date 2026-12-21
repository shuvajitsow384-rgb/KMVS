package com.example.util

import com.example.data.model.Customer
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineOrderEditHelperTest {

    private fun product(
        id: String,
        nameEn: String = "Item $id",
        unitType: String = "piece",
        sellingPrice: Double = 100.0,
        purchasePrice: Double = 70.0,
        currentStock: Double = 10.0,
        secondaryUnitName: String = "",
        secondaryUnitQty: Double = 0.0
    ): Product = Product(
        id = id,
        nameEn = nameEn,
        unitType = unitType,
        sellingPrice = sellingPrice,
        costPrice = purchasePrice,
        currentStock = currentStock,
        secondaryUnitType = secondaryUnitName,
        secondaryUnitRatio = secondaryUnitQty
    )

    private fun order(
        id: String = "ord_101",
        orderNumber: String = "KM-261221-TEST1",
        orderType: String = "DELIVERY",
        items: List<OnlineOrderItem>,
        discountAmount: Double = 0.0,
        deliveryChargePaise: Long = 0L,
        freeDeliveryApplied: Boolean = false,
        freeDeliveryThresholdPaise: Long = 0L
    ): OnlineOrder {
        val subtotalPaise = items.sumOf {
            OnlineOrderEditHelper.computeLineSubtotalPaise(it.unitPrice, it.quantity)
        }
        val discountPaise = CompleteOrderCheckoutLogic.rupeesToPaise(discountAmount)
        val beforeRoundOff = (subtotalPaise - discountPaise).coerceAtLeast(0L) + deliveryChargePaise
        val roundOffPaise = CompleteOrderCheckoutLogic.computeRoundOffPaise(
            beforeRoundOff,
            OrderRoundOffMode.NEAREST_1
        )
        val totalPaise = (beforeRoundOff + roundOffPaise).coerceAtLeast(0L)
        return OnlineOrder(
            id = id,
            orderNumber = orderNumber,
            orderType = orderType,
            status = "PENDING",
            customerName = "Riya Das",
            customerPhone = "9876543210",
            items = items,
            totalAmount = subtotalPaise / 100.0,
            itemsSubtotalPaise = subtotalPaise,
            discountAmount = discountAmount,
            deliveryChargePaise = deliveryChargePaise,
            freeDeliveryApplied = freeDeliveryApplied,
            freeDeliveryThresholdPaise = freeDeliveryThresholdPaise,
            roundOffPaise = roundOffPaise,
            totalPaise = totalPaise,
            finalTotal = totalPaise / 100.0
        )
    }

    @Test
    fun looseUnitDetectionAndSanitizeQtyInput() {
        assertTrue(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("kg"))
        assertTrue(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("GM"))
        assertTrue(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("liter"))
        assertTrue(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("ml"))
        assertFalse(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("piece"))
        assertFalse(OnlineOrderEditHelper.isLooseWeightOrVolumeUnit("packet"))

        assertEquals("1.25", OnlineOrderEditHelper.sanitizeQtyInput("1.25a", isLoose = true))
        assertEquals("1.234", OnlineOrderEditHelper.sanitizeQtyInput("1.2345.6", isLoose = true))
        assertEquals("12", OnlineOrderEditHelper.sanitizeQtyInput("1.2b", isLoose = false))
    }

    @Test
    fun steppingAndLockedUnitPriceRecalculateInPaise() {
        val rice = product(id = "p_rice", nameEn = "Miniket Rice", unitType = "kg", sellingPrice = 80.0, currentStock = 10.0)
        // Order has locked lower price of ₹62.50/kg even though catalog price is ₹80.00/kg
        val ord = order(
            items = listOf(
                OnlineOrderItem(
                    productId = "p_rice",
                    nameEn = "Miniket Rice",
                    quantity = 2.0,
                    unitType = "kg",
                    unitPrice = 62.50,
                    subtotal = 125.0
                )
            )
        )
        val draft = OnlineOrderEditHelper.createInitialDraftLines(ord)
        val stepped = draft.map {
            OnlineOrderEditHelper.stepLineQuantity(it, deltaSteps = -2, maxAllowedQty = 10.0)
        }
        assertEquals("1.5", stepped.first().qtyInput)

        val eval = OnlineOrderEditHelper.evaluateDraft(
            order = ord,
            lines = stepped,
            productMap = mapOf("p_rice" to rice),
            deliveryPolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        )
        assertTrue(eval.canSave)
        assertEquals(62.50, eval.computedItems.first().unitPrice, 0.0001)
        assertEquals(9375L, eval.itemsSubtotalPaise) // 1.5 * 62.50 = ₹93.75
        assertEquals(25L, eval.roundOffPaise) // nearest ₹1 -> ₹94.00
        assertEquals(9400L, eval.totalPaise)
    }

    @Test
    fun enforcesCumulativeStockAcrossPackAndBaseAndBlocksMissingProduct() {
        val sugar = product(
            id = "p_sugar",
            nameEn = "Sugar",
            unitType = "piece",
            sellingPrice = 40.0,
            currentStock = 12.0,
            secondaryUnitName = "packet",
            secondaryUnitQty = 5.0
        )
        val ord = order(
            items = listOf(
                OnlineOrderItem(productId = "p_sugar", nameEn = "Sugar", quantity = 2.0, unitType = "packet", unitPrice = 190.0, subtotal = 380.0), // 10 base
                OnlineOrderItem(productId = "p_sugar", nameEn = "Sugar", quantity = 3.0, unitType = "piece", unitPrice = 40.0, subtotal = 120.0) // 3 base -> total 13 > 12
            )
        )
        val draft = OnlineOrderEditHelper.createInitialDraftLines(ord)
        val evalExceeded = OnlineOrderEditHelper.evaluateDraft(
            order = ord,
            lines = draft,
            productMap = mapOf("p_sugar" to sugar),
            deliveryPolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        )
        assertFalse(evalExceeded.canSave)
        assertEquals(2, evalExceeded.stockExceededLineIds.size)

        // Reducing pieces from 3 -> 2 puts cumulative demand at exactly 12
        val adjusted = draft.mapIndexed { idx, line ->
            if (idx == 1) line.copy(qtyInput = "2") else line
        }
        val evalOk = OnlineOrderEditHelper.evaluateDraft(
            order = ord,
            lines = adjusted,
            productMap = mapOf("p_sugar" to sugar),
            deliveryPolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        )
        assertTrue(evalOk.canSave)

        // Missing product is blocked
        val evalMissing = OnlineOrderEditHelper.evaluateDraft(
            order = ord,
            lines = adjusted,
            productMap = emptyMap(),
            deliveryPolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        )
        assertFalse(evalMissing.canSave)
        assertTrue(evalMissing.stockExceededLineIds.isNotEmpty())
    }

    @Test
    fun emptyOrderIsBlockedAndMentionsReject() {
        val ord = order(
            items = listOf(
                OnlineOrderItem(productId = "p1", nameEn = "Soap", quantity = 1.0, unitType = "piece", unitPrice = 30.0, subtotal = 30.0)
            )
        )
        val eval = OnlineOrderEditHelper.evaluateDraft(
            order = ord,
            lines = emptyList(),
            productMap = mapOf("p1" to product("p1")),
            deliveryPolicy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        )
        assertTrue(eval.isEmpty)
        assertFalse(eval.canSave)
        assertNotNull(eval.blockingReason(isBn = false))
        assertTrue(eval.blockingReason(isBn = false)!!.contains("Reject"))
    }

    @Test
    fun recalculatesDeliveryFeeWhenSubtotalDropsBelowThresholdAndPickupStaysZero() {
        val oil = product(id = "p_oil", nameEn = "Mustard Oil", unitType = "liter", sellingPrice = 160.0, currentStock = 10.0)
        val deliveryOrd = order(
            orderType = "DELIVERY",
            items = listOf(
                OnlineOrderItem(productId = "p_oil", nameEn = "Mustard Oil", quantity = 2.0, unitType = "liter", unitPrice = 160.0, subtotal = 320.0)
            ),
            deliveryChargePaise = 0L,
            freeDeliveryApplied = true,
            freeDeliveryThresholdPaise = 30000L
        )
        val policy = DeliveryChargePolicy(enabled = true, chargePaise = 3000L, freeAbovePaise = 30000L)
        val reducedDraft = OnlineOrderEditHelper.createInitialDraftLines(deliveryOrd).map { it.copy(qtyInput = "1.5") }

        val deliveryEval = OnlineOrderEditHelper.evaluateDraft(
            order = deliveryOrd,
            lines = reducedDraft,
            productMap = mapOf("p_oil" to oil),
            deliveryPolicy = policy
        )
        assertTrue(deliveryEval.canSave)
        assertTrue(deliveryEval.lostFreeDelivery)
        assertFalse(deliveryEval.freeDeliveryApplied)
        assertEquals(24000L, deliveryEval.itemsSubtotalPaise)
        assertEquals(3000L, deliveryEval.deliveryChargePaise)
        assertEquals(27000L, deliveryEval.totalPaise)

        val pickupOrd = deliveryOrd.copy(orderType = "PICKUP", freeDeliveryApplied = false)
        val pickupEval = OnlineOrderEditHelper.evaluateDraft(
            order = pickupOrd,
            lines = reducedDraft,
            productMap = mapOf("p_oil" to oil),
            deliveryPolicy = policy
        )
        assertEquals(0L, pickupEval.deliveryChargePaise)
        assertFalse(pickupEval.lostFreeDelivery)
    }

    @Test
    fun preservesOriginalSnapshotAcrossMultipleEditsAndSyncsCappedDiscountPaise() {
        val prod = product(id = "p1", nameEn = "Tea", unitType = "piece", sellingPrice = 100.0, currentStock = 10.0)
        val originalItems = listOf(
            OnlineOrderItem(productId = "p1", nameEn = "Tea", quantity = 3.0, unitType = "piece", unitPrice = 100.0, subtotal = 300.0)
        )
        val originalOrder = order(
            items = originalItems,
            discountAmount = 150.0
        )
        val policy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)

        // First edit: 3 -> 2
        val draft1 = OnlineOrderEditHelper.createInitialDraftLines(originalOrder).map { it.copy(qtyInput = "2") }
        val eval1 = OnlineOrderEditHelper.evaluateDraft(originalOrder, draft1, mapOf("p1" to prod), policy)
        val saved1 = OnlineOrderEditHelper.buildEditedOrder(originalOrder, eval1, "Only 2 left", nowMs = 1000L)
        assertTrue(saved1.editedByStore)
        assertEquals(1000L, saved1.editedAt)
        assertEquals("Only 2 left", saved1.editedNote)
        assertEquals(3.0, saved1.originalItems.first().quantity, 0.0001)
        assertEquals(300.0, saved1.originalTotalAmount, 0.0001)
        assertEquals(15000L, saved1.originalTotalPaise)

        // Second edit: 2 -> 1 (discount ₹150 should cap to subtotal ₹100)
        val draft2 = OnlineOrderEditHelper.createInitialDraftLines(saved1).map { it.copy(qtyInput = "1") }
        val eval2 = OnlineOrderEditHelper.evaluateDraft(saved1, draft2, mapOf("p1" to prod), policy)
        val saved2 = OnlineOrderEditHelper.buildEditedOrder(saved1, eval2, "Final 1 pack", nowMs = 2000L)
        assertEquals(2000L, saved2.editedAt)
        assertEquals("Final 1 pack", saved2.editedNote)
        // Original snapshot remains untouched from BEFORE edit 1
        assertEquals(3.0, saved2.originalItems.first().quantity, 0.0001)
        assertEquals(300.0, saved2.originalTotalAmount, 0.0001)
        assertEquals(15000L, saved2.originalTotalPaise)
        assertEquals(100.0, saved2.discountAmount, 0.0001)

        val orderRefUpdates = OnlineOrderEditHelper.buildOrderRefEditFirestoreUpdates(saved2)
        assertEquals(10000L, orderRefUpdates["discountPaise"])
        assertEquals(true, orderRefUpdates["editedByStore"])
        assertEquals(1, orderRefUpdates["itemCount"])
    }

    @Test
    fun completionPlanUsesOnlyEditedQuantitiesForStockBillAndKhata() {
        val rice = product(
            id = "p_rice",
            nameEn = "Rice",
            unitType = "kg",
            sellingPrice = 60.0,
            purchasePrice = 45.0,
            currentStock = 10.0
        )
        val customer = Customer(id = "c_1", name = "Riya Das", phone = "9876543210", balance = 50.0)
        val originalOrder = order(
            id = "ord_555",
            orderType = "PICKUP",
            items = listOf(
                OnlineOrderItem(productId = "p_rice", nameEn = "Rice", quantity = 4.0, unitType = "kg", unitPrice = 60.0, subtotal = 240.0)
            )
        )
        val policy = DeliveryChargePolicy(enabled = false, chargePaise = 0L, freeAbovePaise = 0L)
        val draft = OnlineOrderEditHelper.createInitialDraftLines(originalOrder).map { it.copy(qtyInput = "1.5") }
        val eval = OnlineOrderEditHelper.evaluateDraft(originalOrder, draft, mapOf("p_rice" to rice), policy)
        val editedOrder = OnlineOrderEditHelper.buildEditedOrder(originalOrder, eval, "Low stock", nowMs = 5000L)

        // Stock must be untouched before completion
        assertEquals(10.0, rice.currentStock, 0.0001)

        val plan = OnlineOrderSaleHelper.buildCompletionPlan(
            order = editedOrder,
            paymentMode = "CREDIT",
            selectedCustomer = customer,
            existingProductsMap = mapOf("p_rice" to rice),
            nowMs = 6000L,
            roundOffPaise = editedOrder.roundOffPaise,
            deliveryChargePaise = editedOrder.deliveryChargePaise
        ).getOrThrow()

        assertEquals(1.5, plan.productBaseDeductions["p_rice"] ?: -1.0, 0.0001)
        assertEquals(8.5, plan.updatedProducts.first().currentStock, 0.0001)
        assertEquals(1.5, plan.saleItems.first().quantity, 0.0001)
        assertEquals(90.0, plan.sale.finalAmount, 0.0001)
        assertEquals(140.0, plan.updatedCustomer!!.balance, 0.0001)
        assertEquals(90.0, plan.ledgerEntry!!.amount, 0.0001)
    }
}
