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
    val items: List<OnlineOrderItem> = emptyList(),
    val totalAmount: Double = 0.0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val note: String = "",
    val cancellationReason: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
) {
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
