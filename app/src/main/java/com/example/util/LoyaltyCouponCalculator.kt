package com.example.util

import com.example.data.model.Customer
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import java.util.Locale
import kotlin.math.floor
import kotlin.math.min

enum class LoyaltyTier(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val minLifetimePoints: Double
) {
    BRONZE("BRONZE", "Bronze", "ব্রোঞ্জ", 0.0),
    SILVER("SILVER", "Silver", "সিলভার", 250.0),
    GOLD("GOLD", "Gold", "গোল্ড", 1000.0);

    fun label(isBn: Boolean): String = if (isBn) labelBn else labelEn

    companion object {
        fun fromLifetimePoints(points: Double): LoyaltyTier = when {
            points >= GOLD.minLifetimePoints -> GOLD
            points >= SILVER.minLifetimePoints -> SILVER
            else -> BRONZE
        }
    }
}

data class LoyaltyConfig(
    val enabled: Boolean = true,
    val rupeesPerPoint: Double = 100.0,
    val rupeeValuePerPoint: Double = 1.0,
    val maxRedeemPercentOfBill: Double = 50.0,
    val minBillToEarn: Double = 20.0,
    val allowEarnOnCredit: Boolean = true
)

data class LoyaltyRedemptionPreview(
    val pointsToRedeem: Double,
    val discountAmount: Double,
    val maxPointsAllowed: Double
)

data class CouponValidationResult(
    val isValid: Boolean,
    val coupon: RewardCoupon? = null,
    val discountAmount: Double = 0.0,
    val errorEn: String = "",
    val errorBn: String = ""
)

data class SaleLoyaltyDeletionReversal(
    val updatedLoyaltyBalance: Double,
    val updatedLifetimePoints: Double,
    val deltaApplied: Double
)

object LoyaltyCouponCalculator {

    const val TYPE_EARN = "EARN"
    const val TYPE_REDEEM = "REDEEM"
    const val TYPE_REVERSE = "REVERSE"
    const val TYPE_BONUS = "BONUS"

    const val COUPON_FLAT = "FLAT"
    const val COUPON_PERCENT = "PERCENT"

    fun resolveTier(customer: Customer?): LoyaltyTier =
        LoyaltyTier.fromLifetimePoints(customer?.lifetimeLoyaltyPoints ?: 0.0)

    fun pointsToRupees(points: Double, config: LoyaltyConfig): Double =
        BillDiscountCalculator.round2(points.coerceAtLeast(0.0) * config.rupeeValuePerPoint.coerceAtLeast(0.0))

    fun calculatePointsEarned(
        netPayable: Double,
        dueAmount: Double,
        config: LoyaltyConfig
    ): Double {
        if (!config.enabled || config.rupeesPerPoint <= 0.0) return 0.0
        val paidPortion = if (config.allowEarnOnCredit) {
            netPayable.coerceAtLeast(0.0)
        } else {
            (netPayable - dueAmount.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        }
        if (paidPortion < config.minBillToEarn) return 0.0
        return floor(paidPortion / config.rupeesPerPoint).coerceAtLeast(0.0)
    }

    fun calculateMaxRedeemablePoints(
        customerAvailablePoints: Double,
        payableAfterOtherDiscounts: Double,
        config: LoyaltyConfig,
        requestedPoints: Double? = null
    ): LoyaltyRedemptionPreview {
        if (!config.enabled || customerAvailablePoints < 1.0 || payableAfterOtherDiscounts <= 0.0 || config.rupeeValuePerPoint <= 0.0) {
            return LoyaltyRedemptionPreview(0.0, 0.0, 0.0)
        }
        val capPercent = config.maxRedeemPercentOfBill.coerceIn(0.0, 100.0)
        val maxRupeeDiscount = BillDiscountCalculator.round2(payableAfterOtherDiscounts * (capPercent / 100.0))
        val maxPointsByBill = floor(maxRupeeDiscount / config.rupeeValuePerPoint).coerceAtLeast(0.0)
        val maxAvailableWhole = floor(customerAvailablePoints.coerceAtLeast(0.0))
        val maxPointsAllowed = min(maxAvailableWhole, maxPointsByBill).coerceAtLeast(0.0)
        val chosenPoints = if (requestedPoints != null) {
            floor(requestedPoints.coerceIn(0.0, maxPointsAllowed))
        } else {
            maxPointsAllowed
        }
        val discountRupees = BillDiscountCalculator.round2(
            min(chosenPoints * config.rupeeValuePerPoint, payableAfterOtherDiscounts)
        )
        return LoyaltyRedemptionPreview(
            pointsToRedeem = chosenPoints,
            discountAmount = discountRupees,
            maxPointsAllowed = maxPointsAllowed
        )
    }

    fun validateAndComputeCouponDiscount(
        rawCode: String,
        coupons: List<RewardCoupon>,
        eligibleBillAmount: Double,
        nowMillis: Long = System.currentTimeMillis()
    ): CouponValidationResult {
        val code = rawCode.trim().uppercase(Locale.ROOT)
        if (code.isBlank()) {
            return CouponValidationResult(
                isValid = false,
                errorEn = "Enter a coupon code",
                errorBn = "কুপন কোড লিখুন"
            )
        }
        val coupon = coupons.firstOrNull { !it.isDeleted && it.code.trim().equals(code, ignoreCase = true) }
            ?: return CouponValidationResult(
                isValid = false,
                errorEn = "Coupon \"$code\" not found",
                errorBn = "\"$code\" কুপন পাওয়া যায়নি"
            )

        if (!coupon.isActive) {
            return CouponValidationResult(
                isValid = false,
                coupon = coupon,
                errorEn = "Coupon \"$code\" is paused",
                errorBn = "\"$code\" কুপনটি বন্ধ আছে"
            )
        }
        if (coupon.expiryTimestamp > 0L && nowMillis > coupon.expiryTimestamp) {
            return CouponValidationResult(
                isValid = false,
                coupon = coupon,
                errorEn = "Coupon \"$code\" has expired",
                errorBn = "\"$code\" কুপনের মেয়াদ শেষ"
            )
        }
        if (coupon.maxTotalUses > 0 && coupon.usedCount >= coupon.maxTotalUses) {
            return CouponValidationResult(
                isValid = false,
                coupon = coupon,
                errorEn = "Coupon usage limit reached",
                errorBn = "কুপনের ব্যবহারের সীমা শেষ"
            )
        }
        if (eligibleBillAmount + 0.001 < coupon.minBillAmount) {
            val minAmt = PosKhataBreakdownCalculator.formatAmount(coupon.minBillAmount)
            val minAmtBn = BengaliReceiptTranslator.toBengaliDigits(minAmt)
            return CouponValidationResult(
                isValid = false,
                coupon = coupon,
                errorEn = "Minimum bill ₹$minAmt required",
                errorBn = "সর্বনিম্ন বিল ₹$minAmtBn প্রয়োজন"
            )
        }
        val rawDiscount = if (coupon.discountType.equals(COUPON_PERCENT, ignoreCase = true)) {
            val pctAmt = eligibleBillAmount * (coupon.discountValue.coerceIn(0.0, 100.0) / 100.0)
            if (coupon.maxDiscountAmount > 0.0) min(pctAmt, coupon.maxDiscountAmount) else pctAmt
        } else {
            coupon.discountValue.coerceAtLeast(0.0)
        }
        val finalDiscount = BillDiscountCalculator.round2(min(rawDiscount, eligibleBillAmount).coerceAtLeast(0.0))
        if (finalDiscount <= 0.005) {
            return CouponValidationResult(
                isValid = false,
                coupon = coupon,
                errorEn = "Coupon offers ₹0 discount on this bill",
                errorBn = "এই বিলে কুপন ছাড় প্রযোজ্য নয়"
            )
        }
        return CouponValidationResult(
            isValid = true,
            coupon = coupon,
            discountAmount = finalDiscount
        )
    }

    fun computeSaleDeletionLoyaltyReversal(
        sale: Sale,
        customer: Customer
    ): SaleLoyaltyDeletionReversal {
        val earned = sale.loyaltyPointsEarned.coerceAtLeast(0.0)
        val redeemed = sale.loyaltyPointsRedeemed.coerceAtLeast(0.0)
        val delta = redeemed - earned
        val nextBalance = BillDiscountCalculator.round2((customer.loyaltyPoints + delta).coerceAtLeast(0.0))
        val nextLifetime = BillDiscountCalculator.round2((customer.lifetimeLoyaltyPoints - earned).coerceAtLeast(0.0))
        return SaleLoyaltyDeletionReversal(
            updatedLoyaltyBalance = nextBalance,
            updatedLifetimePoints = nextLifetime,
            deltaApplied = BillDiscountCalculator.round2(delta)
        )
    }

    fun formatPoints(points: Double, isBn: Boolean): String {
        val rounded = if (kotlin.math.abs(points - points.toLong()) < 0.05) {
            points.toLong().toString()
        } else {
            String.format(Locale.US, "%.1f", points)
        }
        return if (isBn) BengaliReceiptTranslator.toBengaliDigits(rounded) else rounded
    }
}
