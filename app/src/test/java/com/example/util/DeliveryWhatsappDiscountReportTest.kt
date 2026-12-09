package com.example.util

import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class DeliveryWhatsappDiscountReportTest {

    // -------------------------------------------------------------------------
    // 1. DELIVERY CHARGE: Delivery vs Pickup
    // -------------------------------------------------------------------------

    @Test
    fun deliveryCharge_appliesOnlyToDelivery_zeroForPickup() {
        val policy = DeliveryChargePolicy(
            enabled = true,
            chargePaise = 2000L, // Rs 20
            freeAbovePaise = 50000L // Rs 500
        )

        val deliveryPricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 20000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(2000L, deliveryPricing.deliveryChargePaise)
        assertEquals(32000L, deliveryPricing.payablePaise)
        assertFalse(deliveryPricing.isFreeDeliveryApplied)

        val pickupPricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 20000L,
            isDeliveryOrder = false,
            deliveryPolicy = policy
        )
        assertEquals(0L, pickupPricing.deliveryChargePaise)
        assertEquals(30000L, pickupPricing.payablePaise)
        assertEquals(0L, pickupPricing.amountNeededForFreeDeliveryPaise)
    }

    // -------------------------------------------------------------------------
    // 2. FREE DELIVERY THRESHOLD: just below, exact, just above, evaluated AFTER discount
    // -------------------------------------------------------------------------

    @Test
    fun freeDeliveryThreshold_justBelowExactJustAbove_andEvaluatedAfterDiscount() {
        val policy = DeliveryChargePolicy(
            enabled = true,
            chargePaise = 2000L,
            freeAbovePaise = 50000L // Rs 500.00
        )

        // Just below threshold: Rs 499.99 -> charged Rs 20, needs Re 0.01 more
        val justBelow = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 49999L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 30000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(2000L, justBelow.deliveryChargePaise)
        assertFalse(justBelow.isFreeDeliveryApplied)
        assertEquals(1L, justBelow.amountNeededForFreeDeliveryPaise)

        // Exact threshold: Rs 500.00 -> free delivery!
        val exact = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 50000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 30000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(0L, exact.deliveryChargePaise)
        assertTrue(exact.isFreeDeliveryApplied)
        assertEquals(0L, exact.amountNeededForFreeDeliveryPaise)

        // Just above threshold: Rs 500.01 -> free delivery!
        val justAbove = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 50001L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 30000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(0L, justAbove.deliveryChargePaise)
        assertTrue(justAbove.isFreeDeliveryApplied)

        // Evaluated AFTER discount: Rs 550 subtotal - Rs 60 discount = Rs 490 (< Rs 500) -> NOT free
        val afterDiscountBelow = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 55000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "60",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 30000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(49000L, afterDiscountBelow.itemTotalAfterDiscountPaise)
        assertEquals(2000L, afterDiscountBelow.deliveryChargePaise)
        assertFalse(afterDiscountBelow.isFreeDeliveryApplied)
        assertEquals(1000L, afterDiscountBelow.amountNeededForFreeDeliveryPaise)
        assertEquals(51000L, afterDiscountBelow.payablePaise)

        // freeAbovePaise = 0 means NEVER free
        val neverFreePolicy = DeliveryChargePolicy(
            enabled = true,
            chargePaise = 2500L,
            freeAbovePaise = 0L
        )
        val largeOrder = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 200000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 100000L,
            isDeliveryOrder = true,
            deliveryPolicy = neverFreePolicy
        )
        assertEquals(2500L, largeOrder.deliveryChargePaise)
        assertFalse(largeOrder.isFreeDeliveryApplied)
    }

    // -------------------------------------------------------------------------
    // 3. WAIVE / EDIT DELIVERY CHARGE: Owner/Admin only, Staff blocked
    // -------------------------------------------------------------------------

    @Test
    fun deliveryChargeOverride_requiresOwnerOrAdmin_staffCannotWaiveOrEdit() {
        val policy = DeliveryChargePolicy(enabled = true, chargePaise = 2000L, freeAbovePaise = 50000L)

        // Staff tries to waive delivery to 0 -> blocked, stays Rs 20
        val staffAttempt = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 20000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 10000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            deliveryOverridePaise = 0L,
            deliveryOverrideReason = "Regular customer",
            isOwnerOrAdminOverrideAllowed = false
        )
        assertEquals(2000L, staffAttempt.deliveryChargePaise)
        assertTrue(staffAttempt.deliveryOverrideBlockedForStaff)
        assertFalse(staffAttempt.isDeliveryChargeOverridden)

        // Owner/Admin waives delivery to 0 -> allowed
        val ownerWaive = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 20000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 10000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            deliveryOverridePaise = 0L,
            deliveryOverrideReason = "Loyalty waiver",
            isOwnerOrAdminOverrideAllowed = true
        )
        assertEquals(0L, ownerWaive.deliveryChargePaise)
        assertFalse(ownerWaive.deliveryOverrideBlockedForStaff)
        assertTrue(ownerWaive.isDeliveryChargeOverridden)

        // Owner/Admin edits delivery to Rs 35 -> allowed
        val ownerEdit = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 20000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 10000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            deliveryOverridePaise = 3500L,
            deliveryOverrideReason = "Long distance",
            isOwnerOrAdminOverrideAllowed = true
        )
        assertEquals(3500L, ownerEdit.deliveryChargePaise)
        assertTrue(ownerEdit.isDeliveryChargeOverridden)
        assertEquals(23500L, ownerEdit.payablePaise)
    }

    // -------------------------------------------------------------------------
    // 4. DISCOUNT CAP IGNORES DELIVERY CHARGE & TOTALS ORDER WITH ROUND-OFF
    // -------------------------------------------------------------------------

    @Test
    fun discountCap_appliesToItemSubtotalOnly_neverDeliveryCharge() {
        val policy = DeliveryChargePolicy(enabled = true, chargePaise = 2000L, freeAbovePaise = 50000L)

        // Flat discount of Rs 600 on Rs 300 items + Rs 20 delivery:
        // Discount MUST cap at Rs 300 (item subtotal), delivery Rs 20 remains payable!
        val capped = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "600",
            roundOffMode = OrderRoundOffMode.OFF,
            totalCostPaise = 15000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(30000L, capped.discountPaise)
        assertTrue(capped.discountWasCapped)
        assertEquals(0L, capped.itemTotalAfterDiscountPaise)
        assertEquals(2000L, capped.deliveryChargePaise)
        assertEquals(2000L, capped.payablePaise)
    }

    @Test
    fun totalsOrder_subtotalMinusDiscountPlusDeliveryThenRoundOff_andPnlExcludesDeliveryFromProductMargin() {
        val policy = DeliveryChargePolicy(enabled = true, chargePaise = 2000L, freeAbovePaise = 50000L)

        // Item subtotal: Rs 199.97 (19997p)
        // Discount: Rs 10.00 (1000p) -> items after discount = Rs 189.97 (18997p)
        // Delivery charge: +Rs 20.00 (2000p) -> before round-off = Rs 209.97 (20997p)
        // Round-off (NEAREST_1): +Rs 0.03 (+3p) -> Payable = Rs 210.00 (21000p)
        val pricing = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 19997L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "10",
            roundOffMode = OrderRoundOffMode.NEAREST_1,
            totalCostPaise = 15000L,
            isDeliveryOrder = true,
            deliveryPolicy = policy
        )
        assertEquals(19997L, pricing.subtotalPaise)
        assertEquals(1000L, pricing.discountPaise)
        assertEquals(18997L, pricing.itemTotalAfterDiscountPaise)
        assertEquals(2000L, pricing.deliveryChargePaise)
        assertEquals(20997L, pricing.amountBeforeRoundOffPaise)
        assertEquals(3L, pricing.roundOffPaise)
        assertEquals(21000L, pricing.payablePaise)

        // Verify P&L keeps delivery income separate from product revenue / gross margin
        val now = System.currentTimeMillis()
        val sale = Sale(
            id = "S-DELIV-1",
            datetime = now,
            totalAmount = 199.97,
            discount = 10.0,
            discountPaise = 1000L,
            deliveryChargePaise = 2000L,
            roundOffPaise = 3L,
            finalAmount = 210.00,
            paymentMode = "CASH",
            receivedAmount = 210.00,
            dueAmount = 0.0
        )
        val saleItems = listOf(
            SaleItem(
                id = "SI-1",
                saleId = "S-DELIV-1",
                productId = "P-1",
                productNameEn = "Atta 5kg",
                productNameBn = "আটা ৫ কেজি",
                quantity = 1.0,
                unitType = "piece",
                unitPrice = 199.97,
                costPrice = 150.0,
                subtotal = 199.97
            )
        )
        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = listOf(sale),
            allSaleItems = saleItems,
            products = emptyList(),
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList()
        )
        // Product revenue excludes Rs 20 delivery charge: 210.00 - 20.00 = 190.00
        assertEquals(190.0, snapshot.totalRevenue, 0.01)
        assertEquals(150.0, snapshot.cogs, 0.01)
        // Product Gross Profit = 190.00 - 150.00 = 40.00 (excludes delivery charge!)
        assertEquals(40.0, snapshot.grossProfit, 0.01)
        // Delivery income reported separately as Rs 20.00
        assertEquals(20.0, snapshot.deliveryIncome, 0.01)
        assertEquals(2000L, snapshot.deliveryIncomePaise)
        // Net profit includes both product gross profit (40) + delivery income (20) = 60
        assertEquals(60.0, snapshot.netProfit, 0.01)
    }

    // -------------------------------------------------------------------------
    // 5. WHATSAPP PUBLIC BILL PAYLOAD PRIVACY & TOKEN LENGTH
    // -------------------------------------------------------------------------

    @Test
    fun publicBillPayload_has48CharToken_andExcludesPhoneStaffAndCostPrices() {
        val token = PublicBillHelper.generatePublicBillToken()
        assertEquals(48, token.length)
        assertTrue(token.all { it.isLetterOrDigit() || it == '-' || it == '_' })

        val sale = Sale(
            id = "S-PRIV-1",
            datetime = 1765000000000L,
            customerId = "CUST-SECRET-99",
            totalAmount = 250.0,
            discount = 25.0,
            discountPaise = 2500L,
            discountPercent = 10.0,
            discountReason = "Regular customer",
            discountApprovedBy = "Owner Secret",
            approvedBy = "Owner Secret",
            deliveryChargePaise = 2000L,
            roundOffPaise = 0L,
            finalAmount = 245.0,
            paymentMode = "UPI",
            receivedAmount = 245.0,
            dueAmount = 0.0,
            staffId = "STAFF-007",
            staffName = "Ramesh Cashier"
        )
        val items = listOf(
            SaleItem(
                id = "SI-PRIV-1",
                saleId = "S-PRIV-1",
                productId = "P-1",
                productNameEn = "Mustard Oil 1L",
                productNameBn = "সরিষার তেল ১ লি",
                quantity = 1.0,
                unitType = "piece",
                unitPrice = 250.0,
                costPrice = 175.0, // Sensitive! Must NOT leak!
                subtotal = 250.0
            )
        )

        val payload = PublicBillHelper.buildPublicBillDocumentMap(
            storeName = "Kali Mata Variety Store",
            billNo = "#INV-1001",
            sale = sale,
            items = items,
            createdAtValue = 1765000000000L
        )

        // Required customer-facing fields are present
        assertEquals("Kali Mata Variety Store", payload["storeName"])
        assertEquals("#INV-1001", payload["billNo"])
        assertEquals(2500L, payload["discountPaise"])
        assertEquals(2000L, payload["deliveryChargePaise"])
        assertEquals(0L, payload["roundOffPaise"])
        assertEquals(24500L, payload["totalPaise"])
        assertEquals(24500L, payload["paidPaise"])
        assertEquals(0L, payload["duePaise"])

        // Sensitive fields MUST NOT exist anywhere in root or item maps
        val forbiddenKeys = setOf(
            "customerPhone", "phone", "customerId",
            "staffName", "staffId", "approvedBy", "discountApprovedBy",
            "discountReason", "costPrice", "totalCost", "cost"
        )
        for (key in forbiddenKeys) {
            assertFalse("Payload must not expose '$key'", payload.containsKey(key))
        }
        @Suppress("UNCHECKED_CAST")
        val itemMaps = payload["items"] as List<Map<String, Any>>
        assertEquals(1, itemMaps.size)
        for (key in forbiddenKeys) {
            assertFalse("Item map must not expose '$key'", itemMaps.first().containsKey(key))
        }
        val serializedDump = payload.toString()
        assertFalse(serializedDump.contains("Ramesh"))
        assertFalse(serializedDump.contains("STAFF-007"))
        assertFalse(serializedDump.contains("Owner Secret"))
        assertFalse(serializedDump.contains("175.0"))
        assertFalse(serializedDump.contains("CUST-SECRET-99"))
    }

    // -------------------------------------------------------------------------
    // 6. WHATSAPP PHONE NORMALIZATION (10-digit, +91, invalid) & PROJECT CHECK
    // -------------------------------------------------------------------------

    @Test
    fun whatsappFormatting_handles10DigitAndPlus91_rejectsInvalid_andChecksHostingProject() {
        assertEquals("919876543210", PublicBillHelper.normalizeIndianWhatsappPhone("9876543210"))
        assertEquals("919876543210", PublicBillHelper.normalizeIndianWhatsappPhone("+91 98765-43210"))
        assertEquals("919876543210", PublicBillHelper.normalizeIndianWhatsappPhone("919876543210"))
        assertEquals("919876543210", PublicBillHelper.normalizeIndianWhatsappPhone("09876543210"))

        assertNull(PublicBillHelper.normalizeIndianWhatsappPhone(""))
        assertNull(PublicBillHelper.normalizeIndianWhatsappPhone("12345"))
        assertNull(PublicBillHelper.normalizeIndianWhatsappPhone("0000000000"))
        assertNull(PublicBillHelper.normalizeIndianWhatsappPhone("abc9876543"))

        val msg = PublicBillHelper.buildBilingualBillMessage(
            storeNameEn = "Kali Mata Variety Store",
            storeNameBn = "কালীমাতা ভ্যারাইটি স্টোর",
            billNo = "#INV-55",
            totalPaise = 24500L,
            paidPaise = 20000L,
            duePaise = 4500L,
            billUrl = "https://kmvs-49221.web.app/bill/?t=abc123"
        )
        assertTrue(msg.contains("Kali Mata Variety Store"))
        assertTrue(msg.contains("#INV-55"))
        assertTrue(msg.contains("https://kmvs-49221.web.app/bill/?t=abc123"))

        val wa10 = PublicBillHelper.buildWhatsAppBillUri("9876543210", msg)
        val waPlus91 = PublicBillHelper.buildWhatsAppBillUri("+91 98765-43210", msg)
        assertNotNull(wa10)
        assertEquals(wa10, waPlus91)
        assertTrue(wa10!!.startsWith("https://wa.me/919876543210?text="))
        assertNull(PublicBillHelper.buildWhatsAppBillUri("invalid", msg))

        // Hosting project alignment check
        val aligned = PublicBillHelper.checkProjectAlignment(
            appProjectId = "kmvs-49221",
            hostingBaseUrl = "https://kmvs-49221.web.app"
        )
        assertTrue(aligned.isAligned)

        val mismatched = PublicBillHelper.checkProjectAlignment(
            appProjectId = "other-project-999",
            hostingBaseUrl = "https://kmvs-49221.web.app"
        )
        assertFalse(mismatched.isAligned)
        assertTrue(mismatched.warningMessageEn.contains("kmvs-49221"))
        assertTrue(mismatched.warningMessageEn.contains("other-project-999"))
    }

    // -------------------------------------------------------------------------
    // 7. DAILY DISCOUNT REPORT: Exact Totals, Separate Round-off, Amber Flags, Staff Blocked
    // -------------------------------------------------------------------------

    @Test
    fun dailyDiscountReport_exactTotals_separateRoundOff_amberFlags_andStaffBlocked() {
        // Role access guard: Staff strictly blocked, Owner/Admin allowed
        assertFalse(DailyDiscountReportEngine.canAccessDailyDiscountReport(isOwnerOrAdmin = false))
        assertTrue(DailyDiscountReportEngine.canAccessDailyDiscountReport(isOwnerOrAdmin = true))

        val tz = TimeZone.getTimeZone("UTC")
        val dayStartMs = 1_765_000_000_000L // arbitrary UTC midnight anchor
        val dayEndMs = dayStartMs + 24L * 60L * 60L * 1000L
        val oneDayMs = 24L * 60L * 60L * 1000L

        // 30-day historical baseline: average daily staff discount = Rs 20 (2000p), avg highest % = 5%
        val baselineSales = listOf(
            Sale(
                id = "HIST-1",
                datetime = dayStartMs - 2 * oneDayMs + 1000L,
                totalAmount = 400.0,
                discount = 20.0,
                discountPaise = 2000L,
                discountPercent = 5.0,
                finalAmount = 380.0,
                staffId = "staff_a",
                staffName = "Amit"
            ),
            Sale(
                id = "HIST-2",
                datetime = dayStartMs - 5 * oneDayMs + 1000L,
                totalAmount = 400.0,
                discount = 20.0,
                discountPaise = 2000L,
                discountPercent = 5.0,
                finalAmount = 380.0,
                staffId = "staff_b",
                staffName = "Bikash"
            )
        )

        // Today's sales:
        // 1) Amit: normal Rs 15 discount (3.75%), roundOff -0.05 (-5p) -> NOT flagged
        // 2) Bikash: Rs 60 discount (15%, approved by Owner) -> well above 30-day avg (2000p & 5%) -> FLAGGED AMBER
        // 3) Chitra: Rs 20 discount, sold BELOW cost (payable Rs 80 < cost Rs 90) -> FLAGGED AMBER
        // 4) Non-discounted sale by Amit with roundOff +0.15 (+15p) -> counted in round-off ONLY, NOT discount!
        val daySales = listOf(
            Sale(
                id = "TODAY-1",
                datetime = dayStartMs + 1000L,
                totalAmount = 400.0,
                discount = 15.0,
                discountPaise = 1500L,
                discountPercent = 3.75,
                discountReason = "Regular customer",
                approvedBy = null,
                roundOffPaise = -5L,
                finalAmount = 384.95,
                staffId = "staff_a",
                staffName = "Amit"
            ),
            Sale(
                id = "TODAY-2",
                datetime = dayStartMs + 2000L,
                totalAmount = 400.0,
                discount = 60.0,
                discountPaise = 6000L,
                discountPercent = 15.0,
                discountReason = "Bulk",
                approvedBy = "Owner Admin",
                roundOffPaise = 0L,
                finalAmount = 340.0,
                staffId = "staff_b",
                staffName = "Bikash"
            ),
            Sale(
                id = "TODAY-3",
                datetime = dayStartMs + 3000L,
                totalAmount = 100.0,
                discount = 20.0,
                discountPaise = 2000L,
                discountPercent = 20.0,
                discountReason = "Damaged",
                approvedBy = "Owner Admin",
                roundOffPaise = 0L,
                finalAmount = 80.0,
                staffId = "staff_c",
                staffName = "Chitra"
            ),
            Sale(
                id = "TODAY-4",
                datetime = dayStartMs + 4000L,
                totalAmount = 100.0,
                discount = 0.0,
                discountPaise = 0L,
                discountPercent = 0.0,
                roundOffPaise = 15L,
                finalAmount = 100.15,
                staffId = "staff_a",
                staffName = "Amit"
            )
        )

        val saleItemsBySaleId = mapOf(
            "TODAY-1" to listOf(
                SaleItem(id = "I1", saleId = "TODAY-1", productId = "P1", productNameEn = "Rice", productNameBn = "চাল", unitType = "kg", quantity = 1.0, unitPrice = 400.0, costPrice = 300.0, subtotal = 400.0)
            ),
            "TODAY-2" to listOf(
                SaleItem(id = "I2", saleId = "TODAY-2", productId = "P2", productNameEn = "Oil", productNameBn = "তেল", unitType = "L", quantity = 1.0, unitPrice = 400.0, costPrice = 300.0, subtotal = 400.0)
            ),
            "TODAY-3" to listOf(
                SaleItem(id = "I3", saleId = "TODAY-3", productId = "P3", productNameEn = "Biscuit", productNameBn = "বিস্কুট", unitType = "pack", quantity = 1.0, unitPrice = 100.0, costPrice = 90.0, subtotal = 100.0)
            ),
            "TODAY-4" to listOf(
                SaleItem(id = "I4", saleId = "TODAY-4", productId = "P4", productNameEn = "Salt", productNameBn = "লবণ", unitType = "pack", quantity = 1.0, unitPrice = 100.0, costPrice = 70.0, subtotal = 100.0)
            )
        )

        val report = DailyDiscountReportEngine.buildReport(
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            daySales = daySales,
            baselineSales = baselineSales,
            saleItemsBySaleId = saleItemsBySaleId,
            productsById = emptyMap<String, Product>(),
            maxDiscountWithoutApprovalPct = 10,
            timeZone = tz
        )

        // Exact day totals:
        assertEquals(4, report.totalCompletedSalesCount)
        assertEquals(3, report.totalDiscountedSalesCount)
        assertEquals(1500L + 6000L + 2000L, report.totalDiscountPaise) // 9500p = Rs 95.00
        // Round-off strictly separate from discount: -5p + 0 + 0 + 15p = +10p
        assertEquals(10L, report.totalRoundOffPaise)

        // Per-staff breakdown checks
        val amit = report.staffSummaries.first { it.staffId == "staff_a" }
        assertEquals(1, amit.discountedSalesCount)
        assertEquals(1500L, amit.totalDiscountPaise)
        assertEquals(0, amit.needingApprovalCount)
        assertEquals(mapOf("Regular customer" to 1), amit.reasonBreakdown)
        assertFalse(amit.isFlaggedAmber)

        val bikash = report.staffSummaries.first { it.staffId == "staff_b" }
        assertEquals(6000L, bikash.totalDiscountPaise)
        assertEquals(1, bikash.needingApprovalCount)
        assertTrue(bikash.isDiscountTotalAbove30DayAvg)
        assertTrue(bikash.isHighestPctAbove30DayAvg)
        assertTrue(bikash.isFlaggedAmber)

        val chitra = report.staffSummaries.first { it.staffId == "staff_c" }
        assertEquals(2000L, chitra.totalDiscountPaise)
        assertTrue(chitra.hasBelowCostSale)
        assertTrue(chitra.isFlaggedAmber)
        assertTrue(chitra.sales.first().isBelowCost)
        assertEquals("Owner Admin", chitra.sales.first().approvedBy)
    }

    // -------------------------------------------------------------------------
    // 8. WEB LOCKED DELIVERY CHARGE & TAMPERED MISMATCH DETECTION
    // -------------------------------------------------------------------------

    @Test
    fun webLockedDeliveryCharge_survivesCounterDiscount_withoutRecomputingThreshold() {
        val policy = DeliveryChargePolicy(
            enabled = true,
            chargePaise = 2000L, // Rs 20
            freeAbovePaise = 50000L // Rs 500
        )

        // Scenario A: Customer ordered Rs 510 on web -> earned Free Delivery (locked 0p).
        // Counter gives Rs 30 discount -> items drop to Rs 480 (< Rs 500).
        // Locked web charge MUST stay Rs 0 (free) and MUST NOT raise mismatch!
        val freeWebAfterDiscount = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 51000L,
            totalCostPaise = 30000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "30",
            roundOffMode = OrderRoundOffMode.OFF,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            chargeSource = "web",
            lockedDeliveryChargePaise = 0L,
            lockedFreeDeliveryApplied = true,
            orderItemsSubtotalPaiseForExpectedCheck = 51000L
        )
        assertTrue(freeWebAfterDiscount.isWebChargeLocked)
        assertFalse(freeWebAfterDiscount.hasWebChargeMismatch)
        assertEquals(0L, freeWebAfterDiscount.deliveryChargePaise)
        assertTrue(freeWebAfterDiscount.isFreeDeliveryApplied)
        assertEquals(0L, freeWebAfterDiscount.amountNeededForFreeDeliveryPaise)
        assertEquals(48000L, freeWebAfterDiscount.payablePaise)

        // Scenario B: Customer ordered Rs 350 on web -> locked Rs 20 delivery charge.
        // Counter gives Rs 25 discount -> items Rs 325 + locked Rs 20 delivery = Rs 345.
        val paidWebAfterDiscount = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 35000L,
            totalCostPaise = 20000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "25",
            roundOffMode = OrderRoundOffMode.OFF,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            chargeSource = "web",
            lockedDeliveryChargePaise = 2000L,
            lockedFreeDeliveryApplied = false,
            orderItemsSubtotalPaiseForExpectedCheck = 35000L
        )
        assertTrue(paidWebAfterDiscount.isWebChargeLocked)
        assertFalse(paidWebAfterDiscount.hasWebChargeMismatch)
        assertEquals(2000L, paidWebAfterDiscount.deliveryChargePaise)
        assertFalse(paidWebAfterDiscount.isFreeDeliveryApplied)
        assertEquals(34500L, paidWebAfterDiscount.payablePaise)
    }

    @Test
    fun tamperedWebCharge_raisesMismatchFlag_andOnlyOwnerCanSwitchToExpected() {
        val policy = DeliveryChargePolicy(
            enabled = true,
            chargePaise = 2000L, // Rs 20
            freeAbovePaise = 50000L // Rs 500
        )

        // Tampered Delivery order: Rs 300 items sent deliveryChargePaise = 0 instead of expected Rs 20
        val staffView = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            totalCostPaise = 18000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            isOwnerOrAdminOverrideAllowed = false,
            chargeSource = "web",
            lockedDeliveryChargePaise = 0L,
            lockedFreeDeliveryApplied = false,
            orderItemsSubtotalPaiseForExpectedCheck = 30000L,
            webChargeMismatchChoice = WebChargeMismatchChoice.USE_EXPECTED_SETTINGS
        )
        assertTrue(staffView.hasWebChargeMismatch)
        assertEquals(0L, staffView.webLockedDeliveryChargePaise)
        assertEquals(2000L, staffView.expectedDeliveryChargePaise)
        // Staff cannot switch to expected -> remains locked web charge (0)
        assertEquals(WebChargeMismatchChoice.USE_WEB_LOCKED, staffView.webChargeMismatchChoice)
        assertEquals(0L, staffView.deliveryChargePaise)
        assertEquals(
            "Charge mismatch: web Rs 0 vs expected Rs 20",
            CompleteOrderCheckoutLogic.formatWebChargeMismatchMessage(
                staffView.webLockedDeliveryChargePaise,
                staffView.expectedDeliveryChargePaise,
                isBn = false
            )
        )

        // Owner/Admin CAN choose Expected charge (Rs 20)
        val ownerExpected = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            totalCostPaise = 18000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            isDeliveryOrder = true,
            deliveryPolicy = policy,
            isOwnerOrAdminOverrideAllowed = true,
            chargeSource = "web",
            lockedDeliveryChargePaise = 0L,
            lockedFreeDeliveryApplied = false,
            orderItemsSubtotalPaiseForExpectedCheck = 30000L,
            webChargeMismatchChoice = WebChargeMismatchChoice.USE_EXPECTED_SETTINGS
        )
        assertTrue(ownerExpected.hasWebChargeMismatch)
        assertEquals(WebChargeMismatchChoice.USE_EXPECTED_SETTINGS, ownerExpected.webChargeMismatchChoice)
        assertEquals(2000L, ownerExpected.deliveryChargePaise)
        assertEquals(32000L, ownerExpected.payablePaise)

        // Tampered Pickup order with non-zero web charge (Rs 50 vs expected Rs 0) also raises mismatch
        val tamperedPickup = CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = 30000L,
            totalCostPaise = 18000L,
            discountType = BillDiscountType.AMOUNT,
            rawDiscountInput = "",
            roundOffMode = OrderRoundOffMode.OFF,
            isDeliveryOrder = false,
            deliveryPolicy = policy,
            isOwnerOrAdminOverrideAllowed = true,
            chargeSource = "web",
            lockedDeliveryChargePaise = 5000L,
            orderItemsSubtotalPaiseForExpectedCheck = 30000L,
            webChargeMismatchChoice = WebChargeMismatchChoice.USE_EXPECTED_SETTINGS
        )
        assertTrue(tamperedPickup.hasWebChargeMismatch)
        assertEquals(5000L, tamperedPickup.webLockedDeliveryChargePaise)
        assertEquals(0L, tamperedPickup.expectedDeliveryChargePaise)
        assertEquals(0L, tamperedPickup.deliveryChargePaise)
    }
}

