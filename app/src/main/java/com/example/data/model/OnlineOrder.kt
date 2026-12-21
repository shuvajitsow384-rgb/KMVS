package com.example.data.model

data class OnlineOrderItem(
    val productId: String = "",
    val nameEn: String = "",
    val nameBn: String = "",
    val quantity: Double = 1.0,
    val unitType: String = "piece",
    val unitPrice: Double = 0.0,
    val subtotal: Double = 0.0
)

data class OnlineOrder(
    val id: String = "",
    val orderNumber: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val orderType: String = "PICKUP",
    val deliveryAddress: String = "",
    val deliveryTimeSlot: String = "",
    val status: String = "PENDING",
    val paymentStatus: String = "PENDING",
    val paymentMode: String = "COD",
    val paymentPreference: String = "",
    val items: List<OnlineOrderItem> = emptyList(),
    val totalAmount: Double = 0.0,
    val discountType: String = "",
    val discountValue: Double = 0.0,
    val discountAmount: Double = 0.0,
    val deliveryChargePaise: Long = 0L,
    val deliveryChargeWaiveReason: String = "",
    val roundOffPaise: Long = 0L,
    val finalTotal: Double = 0.0,
    val itemsSubtotalPaise: Long = 0L,
    val freeDeliveryApplied: Boolean = false,
    val freeDeliveryThresholdPaise: Long = 0L,
    val chargeSource: String = "",
    val totalPaise: Long = 0L,
    val chargeLockedAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val note: String = "",
    val cancellationReason: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val publicBillToken: String = "",
    val billLinkSharedAtMs: Long = 0L,
    val editedByStore: Boolean = false,
    val editedAt: Long = 0L,
    val editedNote: String = "",
    val originalItems: List<OnlineOrderItem> = emptyList(),
    val originalTotalAmount: Double = 0.0,
    val originalTotalPaise: Long = 0L
) {
    val isDeliveryOrder: Boolean
        get() = orderType.trim().uppercase().contains("DELIV")

    val isWebChargeLocked: Boolean
        get() = chargeSource.trim().equals("web", ignoreCase = true)

    val hasDiscount: Boolean
        get() = discountAmount > 0.005

    val hasDeliveryCharge: Boolean
        get() = deliveryChargePaise > 0L

    val effectiveFinalTotal: Double
        get() {
            val deliveryRupees = deliveryChargePaise / 100.0
            val roundOffRupees = roundOffPaise / 100.0
            return when {
                finalTotal > 0.0 -> finalTotal
                totalPaise > 0L -> totalPaise / 100.0
                else -> (totalAmount - discountAmount + deliveryRupees + roundOffRupees).coerceAtLeast(0.0)
            }
        }

    val prefersKhataCredit: Boolean
        get() = paymentPreference.trim().equals("KHATA", ignoreCase = true)

    val normalizedStatus: String
        get() = status.trim().uppercase()

    val isPendingTab: Boolean
        get() = normalizedStatus in setOf("", "PENDING", "PLACED", "NEW")

    val isInProgressTab: Boolean
        get() = normalizedStatus in setOf(
            "ACCEPTED",
            "CONFIRMED",
            "PREPARING",
            "PACKING",
            "READY",
            "READY_FOR_PICKUP",
            "OUT_FOR_DELIVERY",
            "IN_PROGRESS"
        )

    val isHistoryTab: Boolean
        get() = !isPendingTab && !isInProgressTab
}
