package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.repository.OnlineOrderCloudBatchCommitter
import com.example.data.repository.OnlineOrderCompletionProcessor
import com.example.data.repository.OnlineOrderLocalStore
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class CompleteOrderCheckoutLogicTest {

    private fun sampleProduct(
        id: String = "prod_1",
        costPrice: Double = 80.0,
        sellingPrice: Double = 100.0,
        stock: Double = 10.0
    ): Product = Product(
        id = id,
        nameEn = "Mustard Oil 1L",
        nameBn = "সরিষার তেল ১ লিটার",
        category = "Grocery",
        unitType = "piece",
        costPrice = costPrice,
        sellingPrice = sellingPrice,
        currentStock = stock,
        lowStockThreshold = 2.0,
        isOnlineVisible = true
    )

    private fun sampleOrder(
        id: String = "ord_100",
        status: String = "ACCEPTED",
        unitPrice: Double = 123.03,
        qty: Double = 1.0,
        totalAmount: Double = 123.03
    ): OnlineOrder = OnlineOrder(
        id = id,
        orderNumber = "KM-261208-AB12C",
        customerId = "uid_cust_1",
        customerName = "Ramesh Das",
        customerPhone = "9876543210",
        orderType = "DELIVERY",
        status = status,
        paymentMode = "CASH",
        paymentStatus = "PENDING",
        totalAmount = totalAmount,
        items = listOf(
            OnlineOrderItem(
                productId = "prod_1",
                nameEn = "Mustard Oil 1L",
                nameBn = "সরিষার তেল ১ লিটার",
                quantity = qty,
                unitType = "piece",
                unitPrice = unitPrice,
                subtotal = totalAmount
            )
        )
    )

    private fun sampleCustomer(
        id: String = "cust_1",
        balance: Double = 200.0,
        creditLimit: Double = 1000.0
    ): Customer = Customer(
        id = id,
        name = "Ramesh Das",
        phone = "9876543210",
        balance = balance,
        creditLimit = creditLimit
    )

    // -------------------------------------------------------------------------
    // 1. Discount caps, invalid/negative rejection, and approval threshold
    // -------------------------------------------------------------------------

    @Test
    fun discountCaps_flatCappedAtSubtotal_percentCappedAt100_negativesAndInvalidIgnored() {
        // Flat above subtotal is capped at subtotal
        val flatOver = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 25_000L, // ₹250.00
            totalCostPaise = 18_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "400",
            roundOffMode = OrderRoundOffMode.OFF
        )
        assertTrue(flatOver.discountWasCapped)
        assertEquals(25_000L, flatOver.discountPaise)
        assertEquals(0L, flatOver.payablePaise)

        // Percent above 100% is capped at 100%
        val pctOver = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 25_000L,
            totalCostPaise = 18_000L,
            discountType = BillDiscountType.PERCENT,
            rawDiscountInput = "150",
            roundOffMode = OrderRoundOffMode.OFF
        )
        assertTrue(pctOver.discountWasCapped)
        assertEquals(25_000L, pctOver.discountPaise)
        assertEquals(0L, pctOver.payablePaise)

        // Negative & invalid inputs ignored cleanly
        assertFalse(CompleteOrderCheckoutLogic.isAcceptableDecimalInput("-10"))
        assertFalse(CompleteOrderCheckoutLogic.isAcceptableDecimalInput("12.345"))
        assertFalse(CompleteOrderCheckoutLogic.isAcceptableDecimalInput("abc"))
        assertTrue(CompleteOrderCheckoutLogic.isAcceptableDecimalInput("12.50"))

        val negativeIgnored = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 25_000L,
            totalCostPaise = 18_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "-50",
            roundOffMode = OrderRoundOffMode.OFF
        )
        assertEquals(0L, negativeIgnored.discountPaise)
        assertEquals(25_000L, negativeIgnored.payablePaise)

        // Approval threshold (default 10%): exact 10% allowed, 10.01% requires approval
        val exact10 = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 10_000L, // ₹100.00
            totalCostPaise = 5_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "10.00",
            roundOffMode = OrderRoundOffMode.OFF,
            maxDiscountWithoutApprovalPct = 10
        )
        assertFalse(exact10.requiresDiscountApproval)

        val above10 = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 10_000L,
            totalCostPaise = 5_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "10.01",
            roundOffMode = OrderRoundOffMode.OFF,
            maxDiscountWithoutApprovalPct = 10
        )
        assertTrue(above10.requiresDiscountApproval)
    }

    // -------------------------------------------------------------------------
    // 2. Round-off modes & separate storage from discount/items
    // -------------------------------------------------------------------------

    @Test
    fun roundOff_offNearestAndDown_exactPaiseAndStoredSeparately() {
        val subtotal = 12_303L // ₹123.03

        val off = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = subtotal,
            totalCostPaise = 8_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF
        )
        assertEquals(0L, off.roundOffPaise)
        assertEquals(12_303L, off.payablePaise)

        val nearestDown = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = subtotal,
            totalCostPaise = 8_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.NEAREST_1
        )
        assertEquals(-3L, nearestDown.roundOffPaise)
        assertEquals(12_300L, nearestDown.payablePaise)
        assertEquals("Round off -0.03", CompleteOrderCheckoutLogic.formatRoundOffDisplay(nearestDown.roundOffPaise))

        val nearestUp = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 12_350L, // ₹123.50
            totalCostPaise = 8_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.NEAREST_1
        )
        assertEquals(50L, nearestUp.roundOffPaise)
        assertEquals(12_400L, nearestUp.payablePaise)
        assertEquals("Round off +0.50", CompleteOrderCheckoutLogic.formatRoundOffDisplay(nearestUp.roundOffPaise))

        val down = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 12_399L, // ₹123.99
            totalCostPaise = 8_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.DOWN_1
        )
        assertEquals(-99L, down.roundOffPaise)
        assertEquals(12_300L, down.payablePaise)

        // Verify buildCompletionPlan stores roundOffPaise separately, never mixed into discount or item prices
        val order = sampleOrder(unitPrice = 123.03, qty = 1.0, totalAmount = 123.03)
        val prod = sampleProduct(sellingPrice = 123.03, costPrice = 80.0)
        val plan = OnlineOrderSaleHelper.buildCompletionPlan(
            order = order,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            selectedCustomer = null,
            existingProductsMap = mapOf(prod.id to prod),
            discountType = BillDiscountType.AMOUNT,
            discountValue = 10.0,
            discountPaiseOverride = 1_000L,
            roundOffPaise = -3L,
            discountReason = "Regular customer",
            discountApprovedBy = "Store Owner"
        ).getOrThrow()

        assertEquals(-3L, plan.sale.roundOffPaise)
        assertEquals(10.0, plan.sale.discount, 0.0001)
        assertEquals(113.0, plan.sale.finalAmount, 0.0001) // 123.03 - 10.00 - 0.03 = 113.00
        assertEquals(10.0, plan.saleItems.single().billDiscountShare, 0.0001)
        assertEquals(123.03, plan.saleItems.single().unitPrice, 0.0001)
        assertEquals("Regular customer", plan.sale.discountReason)
        assertEquals("Store Owner", plan.sale.discountApprovedBy)
    }

    // -------------------------------------------------------------------------
    // 3. Below-cost block & Owner/Admin override
    // -------------------------------------------------------------------------

    @Test
    fun belowCost_blocksWithoutOverride_unblocksWithOwnerOverride() {
        val pricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 10_000L, // ₹100.00
            totalCostPaise = 8_500L, // ₹85.00 cost
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "20", // ₹80.00 payable -> ₹5.00 loss
            roundOffMode = OrderRoundOffMode.OFF,
            maxDiscountWithoutApprovalPct = 25
        )
        assertTrue(pricing.isBelowCost)
        assertEquals(500L, pricing.lossPaise)

        val blocked = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = null,
            cashReceivedInput = "80",
            isDiscountApproved = true,
            isBelowCostOverrideApproved = false
        )
        assertFalse(blocked.canComplete)
        assertTrue(blocked.blockingReasons.any { it.contains("below total item cost", ignoreCase = true) })

        val allowed = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = null,
            cashReceivedInput = "80",
            isDiscountApproved = true,
            isBelowCostOverrideApproved = true
        )
        assertTrue(allowed.canComplete)
    }

    // -------------------------------------------------------------------------
    // 4. Cash change, shortfall to Khata, and excess cash Return vs Adjust to due
    // -------------------------------------------------------------------------

    @Test
    fun cashPayment_noDefaultSelection_changeAndExcessAdjustToDueCappedAtPreviousDue() {
        val pricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 12_300L, // ₹123.00
            totalCostPaise = 8_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.NEAREST_1
        )

        // No payment method chosen -> disabled
        val noMethod = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = null,
            selectedCustomer = null
        )
        assertFalse(noMethod.canComplete)

        // Cash ₹200 for ₹123 bill -> ₹77 change
        val cashChange = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = null,
            cashReceivedInput = "200"
        )
        assertTrue(cashChange.canComplete)
        assertEquals(7_700L, cashChange.changeToReturnPaise)
        assertEquals(0L, cashChange.adjustToDuePaise)

        // Cash ₹500 for ₹123 bill (excess ₹377), customer has ₹200 previous due:
        // Adjust to due must cap at ₹200 and return ₹177 change!
        val custWithDue = sampleCustomer(balance = 200.0, creditLimit = 1000.0)
        val adjustEval = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = custWithDue,
            cashReceivedInput = "500",
            excessCashAction = ExcessCashAction.ADJUST_TO_DUE
        )
        assertTrue(adjustEval.canComplete)
        assertEquals(37_700L, adjustEval.excessPaise)
        assertEquals(20_000L, adjustEval.maxAdjustableToDuePaise)
        assertEquals(20_000L, adjustEval.adjustToDuePaise)
        assertEquals(17_700L, adjustEval.changeToReturnPaise)
        assertEquals(0L, adjustEval.customerProjectedDuePaise)

        // Verify buildCompletionPlan emits PAYMENT_RECEIVED ledger entry for the adjusted ₹200
        val order = sampleOrder(unitPrice = 123.0, totalAmount = 123.0)
        val prod = sampleProduct(sellingPrice = 123.0, costPrice = 80.0)
        val plan = OnlineOrderSaleHelper.buildCompletionPlan(
            order = order,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            selectedCustomer = custWithDue,
            existingProductsMap = mapOf(prod.id to prod),
            receivedAmountPaise = adjustEval.appliedToBillPaise,
            dueAmountPaise = 0L,
            khataDepositPaise = adjustEval.adjustToDuePaise
        ).getOrThrow()
        assertEquals(1, plan.extraLedgerEntries.size)
        assertEquals("PAYMENT_RECEIVED", plan.extraLedgerEntries.single().type)
        assertEquals(200.0, plan.extraLedgerEntries.single().amount, 0.0001)
        assertEquals(0.0, plan.updatedCustomer!!.balance, 0.0001)

        // Cash shortfall (₹100 for ₹123) -> blocked unless putCashShortfallOnKhata = true
        val cashShortBlocked = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = custWithDue,
            cashReceivedInput = "100",
            putCashShortfallOnKhata = false
        )
        assertFalse(cashShortBlocked.canComplete)
        assertTrue(cashShortBlocked.canOfferPutRestOnKhata)
        assertEquals(2_300L, cashShortBlocked.shortfallPaise)

        val cashShortOnKhata = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Cash,
            selectedCustomer = custWithDue,
            cashReceivedInput = "100",
            putCashShortfallOnKhata = true
        )
        assertTrue(cashShortOnKhata.canComplete)
        assertEquals(10_000L, cashShortOnKhata.appliedToBillPaise)
        assertEquals(2_300L, cashShortOnKhata.dueToKhataPaise)
        assertEquals(22_300L, cashShortOnKhata.customerProjectedDuePaise)
    }

    // -------------------------------------------------------------------------
    // 5. Split payment (Cash+Khata & UPI+Khata)
    // -------------------------------------------------------------------------

    @Test
    fun splitPayment_recordsUpfrontAndRemainingDueToKhata() {
        val pricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 50_000L, // ₹500.00
            totalCostPaise = 30_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.NEAREST_1
        )
        val cust = sampleCustomer(balance = 100.0, creditLimit = 1000.0)

        // Split UPI requires ticking confirmation
        val splitUpiUnconfirmed = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Split,
            selectedCustomer = cust,
            splitUpfrontMethod = SplitUpfrontMethod.UPI,
            splitUpfrontInput = "200",
            upiReceivedConfirmed = false
        )
        assertFalse(splitUpiUnconfirmed.canComplete)
        assertEquals(20_000L, splitUpiUnconfirmed.upiQrAmountPaise)

        val splitUpiConfirmed = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Split,
            selectedCustomer = cust,
            splitUpfrontMethod = SplitUpfrontMethod.UPI,
            splitUpfrontInput = "200",
            upiReceivedConfirmed = true
        )
        assertTrue(splitUpiConfirmed.canComplete)
        assertEquals(20_000L, splitUpiConfirmed.appliedToBillPaise)
        assertEquals(30_000L, splitUpiConfirmed.dueToKhataPaise)
        assertEquals(40_000L, splitUpiConfirmed.customerProjectedDuePaise)

        val order = sampleOrder(unitPrice = 500.0, totalAmount = 500.0)
        val prod = sampleProduct(sellingPrice = 500.0, costPrice = 300.0)
        val plan = OnlineOrderSaleHelper.buildCompletionPlan(
            order = order,
            paymentMode = splitUpiConfirmed.effectiveStoragePaymentMode,
            selectedCustomer = cust,
            existingProductsMap = mapOf(prod.id to prod),
            receivedAmountPaise = splitUpiConfirmed.appliedToBillPaise,
            dueAmountPaise = splitUpiConfirmed.dueToKhataPaise,
            utrLast4 = "9876"
        ).getOrThrow()

        assertEquals("PARTIAL", plan.orderPaymentStatus)
        assertEquals(200.0, plan.sale.receivedAmount, 0.0001)
        assertEquals(300.0, plan.sale.dueAmount, 0.0001)
        assertEquals("9876", plan.sale.utrLast4)
        assertNotNull(plan.ledgerEntry)
        assertEquals("SALE_CREDIT", plan.ledgerEntry!!.type)
        assertEquals(300.0, plan.ledgerEntry!!.amount, 0.0001)
        assertEquals(400.0, plan.updatedCustomer!!.balance, 0.0001)
    }

    // -------------------------------------------------------------------------
    // 6. Over-limit Credit protection
    // -------------------------------------------------------------------------

    @Test
    fun creditOverLimit_blockedWithoutOwnerApproval_allowedWithOwnerApproval() {
        val pricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30_000L, // ₹300.00
            totalCostPaise = 20_000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.NEAREST_1
        )
        val custNearLimit = sampleCustomer(balance = 800.0, creditLimit = 1000.0) // New due = ₹1100 (+₹100 over)

        val blocked = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Credit,
            selectedCustomer = custNearLimit,
            isCreditLimitOverrideApproved = false
        )
        assertFalse(blocked.canComplete)
        assertTrue(blocked.isOverCreditLimit)
        assertEquals(10_000L, blocked.overCreditLimitByPaise)
        assertEquals(110_000L, blocked.customerProjectedDuePaise)

        val approved = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = OrderPaymentChoice.Credit,
            selectedCustomer = custNearLimit,
            isCreditLimitOverrideApproved = true
        )
        assertTrue(approved.canComplete)
        assertTrue(approved.isOverCreditLimit)
    }

    // -------------------------------------------------------------------------
    // 7. Double-tap completion, already-completed rejection & non-negative stock
    // -------------------------------------------------------------------------

    @Test
    fun completionProcessor_doubleTapCommitsOnce_alreadyCompletedRejected_stockNeverNegative() = runBlocking {
        val prod = sampleProduct(id = "prod_1", stock = 2.0, sellingPrice = 100.0, costPrice = 70.0)
        // Order requests 5 pieces while stock is only 2 -> shortage warning & stock floors at 0
        val order = sampleOrder(id = "ord_dbl", status = "ACCEPTED", unitPrice = 100.0, qty = 5.0, totalAmount = 500.0)
        val shortages = CompleteOrderCheckoutLogic.findStockShortages(order, mapOf(prod.id to prod))
        assertEquals(1, shortages.size)
        assertEquals(5.0, shortages.single().requestedBaseQty, 0.0001)
        assertEquals(2.0, shortages.single().availableBaseStock, 0.0001)

        val fakeStore = InMemoryLocalStore(mutableMapOf(prod.id to prod))
        val cloudCommits = AtomicInteger(0)
        val processor = OnlineOrderCompletionProcessor(
            localStore = fakeStore,
            cloudBatchCommitter = OnlineOrderCloudBatchCommitter { _, _ ->
                delay(40L)
                cloudCommits.incrementAndGet()
                Result.success(Unit)
            }
        )

        // Concurrent double-tap
        val first = async {
            processor.completeOrder(
                order = order,
                paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
                selectedCustomer = null
            )
        }
        val second = async {
            delay(5L)
            processor.completeOrder(
                order = order,
                paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
                selectedCustomer = null
            )
        }

        val r1 = first.await()
        val r2 = second.await()
        assertTrue("First tap must succeed", r1.isSuccess)
        assertEquals("Cloud transaction must run only once", 1, cloudCommits.get())
        assertTrue(
            "Second concurrent tap must either fail as in-flight or return alreadyCompleted",
            r2.isFailure || r2.getOrNull()?.alreadyCompleted == true
        )
        assertEquals("Stock must never go negative", 0.0, fakeStore.products[prod.id]!!.currentStock, 0.0001)

        // Completing an already COMPLETED order must be strictly rejected
        val alreadyCompletedOrder = order.copy(status = "COMPLETED")
        val completedRejection = processor.completeOrder(
            order = alreadyCompletedOrder,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            selectedCustomer = null
        )
        assertTrue("Already COMPLETED order must be rejected", completedRejection.isFailure)
        assertEquals("No extra cloud write for COMPLETED order", 1, cloudCommits.get())

        // Completing a CANCELLED order must be strictly rejected
        val cancelledOrder = order.copy(id = "ord_cancel", status = "CANCELLED")
        val cancelledRejection = processor.completeOrder(
            order = cancelledOrder,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            selectedCustomer = null
        )
        assertTrue("CANCELLED order must be rejected", cancelledRejection.isFailure)
        assertEquals("No extra cloud write for CANCELLED order", 1, cloudCommits.get())
    }

    private class InMemoryLocalStore(
        val products: MutableMap<String, Product> = ConcurrentHashMap()
    ) : OnlineOrderLocalStore {
        val sales = ConcurrentHashMap<String, Sale>()
        val saleItems = ConcurrentHashMap<String, List<SaleItem>>()
        val customers = ConcurrentHashMap<String, Customer>()
        val ledgers = ConcurrentHashMap<String, LedgerEntry>()

        override suspend fun getSaleById(saleId: String): Sale? = sales[saleId]
        override suspend fun getItemsForSaleSync(saleId: String): List<SaleItem> = saleItems[saleId].orEmpty()
        override suspend fun getProductById(productId: String): Product? = products[productId]
        override suspend fun getCustomerById(customerId: String): Customer? = customers[customerId]
        override suspend fun getLedgerEntriesForPartySync(partyId: String): List<LedgerEntry> =
            ledgers.values.filter { it.partyId == partyId }

        override suspend fun commitPlanLocally(plan: OnlineOrderCompletionPlan) {
            sales[plan.sale.id] = plan.sale
            saleItems[plan.sale.id] = plan.saleItems
            plan.updatedProducts.forEach { products[it.id] = it }
            plan.allLedgerEntries.forEach { ledgers[it.id] = it }
            plan.updatedCustomer?.let { customers[it.id] = it }
        }

        override suspend fun markPlanSynced(plan: OnlineOrderCompletionPlan) {
            sales[plan.sale.id] = plan.sale.copy(needsSync = false)
            plan.updatedProducts.forEach { products[it.id] = it.copy(needsSync = false) }
            plan.allLedgerEntries.forEach { ledgers[it.id] = it.copy(needsSync = false) }
            plan.updatedCustomer?.let { customers[it.id] = it.copy(needsSync = false) }
        }

        override suspend fun rollbackPlanLocally(plan: OnlineOrderCompletionPlan) {
            sales.remove(plan.sale.id)
            saleItems.remove(plan.sale.id)
            plan.originalProducts.forEach { products[it.id] = it }
            plan.allLedgerEntries.forEach { ledgers.remove(it.id) }
            plan.originalCustomer?.let { customers[it.id] = it }
        }
    }
}
