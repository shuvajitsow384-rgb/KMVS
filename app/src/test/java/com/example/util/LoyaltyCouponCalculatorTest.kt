package com.example.util

import com.example.data.model.Customer
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoyaltyCouponCalculatorTest {

    @Test
    fun resolveTier_classifiesBronzeSilverAndGold() {
        assertEquals(LoyaltyTier.BRONZE, LoyaltyCouponCalculator.resolveTier(Customer(id = "1", lifetimeLoyaltyPoints = 0.0)))
        assertEquals(LoyaltyTier.BRONZE, LoyaltyCouponCalculator.resolveTier(Customer(id = "2", lifetimeLoyaltyPoints = 249.9)))
        assertEquals(LoyaltyTier.SILVER, LoyaltyCouponCalculator.resolveTier(Customer(id = "3", lifetimeLoyaltyPoints = 250.0)))
        assertEquals(LoyaltyTier.GOLD, LoyaltyCouponCalculator.resolveTier(Customer(id = "4", lifetimeLoyaltyPoints = 1000.0)))
    }

    @Test
    fun calculatePointsEarned_respectsEnabledMinBillAndCreditSetting() {
        val config = LoyaltyConfig(
            enabled = true,
            rupeesPerPoint = 50.0,
            rupeeValuePerPoint = 1.0,
            maxRedeemPercentOfBill = 50.0,
            minBillToEarn = 40.0,
            allowEarnOnCredit = false
        )
        assertEquals(0.0, LoyaltyCouponCalculator.calculatePointsEarned(30.0, 0.0, config), 0.001)
        assertEquals(3.0, LoyaltyCouponCalculator.calculatePointsEarned(175.0, 0.0, config), 0.001)
        // Credit disallowed -> only paid portion (175 - 100 = 75) earns 1 pt
        assertEquals(1.0, LoyaltyCouponCalculator.calculatePointsEarned(175.0, 100.0, config), 0.001)

        val creditAllowed = config.copy(allowEarnOnCredit = true)
        assertEquals(3.0, LoyaltyCouponCalculator.calculatePointsEarned(175.0, 100.0, creditAllowed), 0.001)
        assertEquals(0.0, LoyaltyCouponCalculator.calculatePointsEarned(500.0, 0.0, config.copy(enabled = false)), 0.001)
    }

    @Test
    fun calculateMaxRedeemablePoints_enforcesBillCapAndAvailablePoints() {
        val config = LoyaltyConfig(
            enabled = true,
            rupeesPerPoint = 100.0,
            rupeeValuePerPoint = 1.0,
            maxRedeemPercentOfBill = 50.0
        )
        // ₹300 bill -> max 50% = ₹150; customer has 200 pts -> capped at 150 pts
        val cappedByBill = LoyaltyCouponCalculator.calculateMaxRedeemablePoints(
            customerAvailablePoints = 200.0,
            payableAfterOtherDiscounts = 300.0,
            config = config
        )
        assertEquals(150.0, cappedByBill.maxPointsAllowed, 0.001)
        assertEquals(150.0, cappedByBill.pointsToRedeem, 0.001)
        assertEquals(150.0, cappedByBill.discountAmount, 0.001)

        // Customer requests 40 pts -> 40 pts (₹40)
        val requested = LoyaltyCouponCalculator.calculateMaxRedeemablePoints(
            customerAvailablePoints = 200.0,
            payableAfterOtherDiscounts = 300.0,
            config = config,
            requestedPoints = 40.0
        )
        assertEquals(40.0, requested.pointsToRedeem, 0.001)
        assertEquals(40.0, requested.discountAmount, 0.001)
    }

    @Test
    fun validateAndComputeCouponDiscount_handlesFlatPercentCapsExpiryAndLimits() {
        val now = 1_700_000_000_000L
        val coupons = listOf(
            RewardCoupon(
                id = "c-flat",
                code = "SAVE50",
                discountType = LoyaltyCouponCalculator.COUPON_FLAT,
                discountValue = 50.0,
                minBillAmount = 200.0,
                isActive = true
            ),
            RewardCoupon(
                id = "c-pct",
                code = "FEST10",
                discountType = LoyaltyCouponCalculator.COUPON_PERCENT,
                discountValue = 10.0,
                minBillAmount = 100.0,
                maxDiscountAmount = 75.0,
                isActive = true
            ),
            RewardCoupon(
                id = "c-expired",
                code = "OLD20",
                discountType = LoyaltyCouponCalculator.COUPON_FLAT,
                discountValue = 20.0,
                expiryTimestamp = now - 10_000L,
                isActive = true
            ),
            RewardCoupon(
                id = "c-usedup",
                code = "ONCE",
                discountType = LoyaltyCouponCalculator.COUPON_FLAT,
                discountValue = 25.0,
                maxTotalUses = 5,
                usedCount = 5,
                isActive = true
            ),
            RewardCoupon(
                id = "c-paused",
                code = "PAUSED",
                discountType = LoyaltyCouponCalculator.COUPON_FLAT,
                discountValue = 30.0,
                isActive = false
            )
        )

        val flatLowBill = LoyaltyCouponCalculator.validateAndComputeCouponDiscount("save50", coupons, 150.0, now)
        assertFalse(flatLowBill.isValid)
        assertTrue(flatLowBill.errorBn.contains("সর্বনিম্ন বিল"))

        val flatOk = LoyaltyCouponCalculator.validateAndComputeCouponDiscount("save50", coupons, 250.0, now)
        assertTrue(flatOk.isValid)
        assertEquals(50.0, flatOk.discountAmount, 0.001)

        // 10% of 1000 = 100, capped at maxDiscountAmount = 75
        val pctCapped = LoyaltyCouponCalculator.validateAndComputeCouponDiscount("FEST10", coupons, 1000.0, now)
        assertTrue(pctCapped.isValid)
        assertEquals(75.0, pctCapped.discountAmount, 0.001)

        assertFalse(LoyaltyCouponCalculator.validateAndComputeCouponDiscount("OLD20", coupons, 500.0, now).isValid)
        assertFalse(LoyaltyCouponCalculator.validateAndComputeCouponDiscount("ONCE", coupons, 500.0, now).isValid)
        assertFalse(LoyaltyCouponCalculator.validateAndComputeCouponDiscount("PAUSED", coupons, 500.0, now).isValid)
    }

    @Test
    fun computeSaleDeletionLoyaltyReversal_restoresRedeemedAndDeductsEarned() {
        val customer = Customer(
            id = "cust-1",
            name = "Sumit",
            loyaltyPoints = 85.0,
            lifetimeLoyaltyPoints = 220.0
        )
        val sale = Sale(
            id = "sale-1",
            loyaltyPointsEarned = 15.0,
            loyaltyPointsRedeemed = 30.0
        )
        val reversal = LoyaltyCouponCalculator.computeSaleDeletionLoyaltyReversal(sale, customer)
        // +30 redeemed restored - 15 earned reversed => +15 delta -> 100 balance, 205 lifetime
        assertEquals(100.0, reversal.updatedLoyaltyBalance, 0.001)
        assertEquals(205.0, reversal.updatedLifetimePoints, 0.001)
        assertEquals(15.0, reversal.deltaApplied, 0.001)
        assertEquals("১২", LoyaltyCouponCalculator.formatPoints(12.0, isBn = true))
    }
}
