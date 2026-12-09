package com.example.util

import com.example.data.model.OnlineOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineOrderScanResolverTest {

    private fun makeOrder(
        id: String,
        orderNumber: String,
        status: String,
        customerName: String = "Customer $id",
        createdAt: Long = 1000L
    ) = OnlineOrder(
        id = id,
        orderNumber = orderNumber,
        customerName = customerName,
        status = status,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    @Test
    fun exactOrderNumberResolvesFirstAndOpensCompleteDialog() {
        val activeExact = makeOrder("o1", "KM-261208-EPBP2", "OUT_FOR_DELIVERY")
        val otherActiveSameSuffix = makeOrder("o2", "KM-261207-EPBP2", "ACCEPTED")

        val result = OnlineOrderScanResolver.resolveScannedOrder(
            rawScan = "KM-261208-EPBP2",
            orders = listOf(otherActiveSameSuffix, activeExact)
        )

        assertTrue(result is OrderScanResolution.OpenCompleteDialog)
        assertEquals("o1", (result as OrderScanResolution.OpenCompleteDialog).order.id)
    }

    @Test
    fun scanBySuffixResolvesActiveOrderAndIgnoresCompletedOrderWithSameSuffix() {
        val completedOld = makeOrder("o_old", "KM-261201-EPBP2", "COMPLETED", createdAt = 1000L)
        val activeCurrent = makeOrder("o_now", "KM-261208-EPBP2", "READY", createdAt = 2000L)

        val result = OnlineOrderScanResolver.resolveScannedOrder(
            rawScan = "EPBP2",
            orders = listOf(completedOld, activeCurrent)
        )

        assertTrue(result is OrderScanResolution.OpenCompleteDialog)
        assertEquals("o_now", (result as OrderScanResolution.OpenCompleteDialog).order.id)
    }

    @Test
    fun scanBySuffixWithMultipleActiveMatchesReturnsPickerCandidates() {
        val active1 = makeOrder("o1", "KM-261207-EPBP2", "ACCEPTED", createdAt = 1000L)
        val active2 = makeOrder("o2", "KM-261208-EPBP2", "OUT_FOR_DELIVERY", createdAt = 2000L)
        val completed = makeOrder("o3", "KM-261206-EPBP2", "COMPLETED", createdAt = 500L)

        val result = OnlineOrderScanResolver.resolveScannedOrder(
            rawScan = "epbp2",
            orders = listOf(active1, completed, active2)
        )

        assertTrue(result is OrderScanResolution.MultipleMatches)
        val candidates = (result as OrderScanResolution.MultipleMatches).candidates
        assertEquals(2, candidates.size)
        assertEquals(listOf("o2", "o1"), candidates.map { it.id })
    }

    @Test
    fun legacyOrderScanQrPayloadStillResolves() {
        val activeOrder = makeOrder("ord_77", "KM-261207-8O3MB", "ACCEPTED")
        val legacyQrUrl = "${OnlineOrderThermalPrinter.ONLINE_ORDER_TRACK_BASE_URL}?order=KM-261207-8O3MB"

        val res1 = OnlineOrderScanResolver.resolveScannedOrder(legacyQrUrl, listOf(activeOrder))
        assertTrue(res1 is OrderScanResolution.OpenCompleteDialog)
        assertEquals("ord_77", (res1 as OrderScanResolution.OpenCompleteDialog).order.id)

        val legacyEncodedHashUrl = "${OnlineOrderThermalPrinter.ONLINE_ORDER_TRACK_BASE_URL}?order=%23KM-261207-8O3MB"
        val res2 = OnlineOrderScanResolver.resolveScannedOrder(legacyEncodedHashUrl, listOf(activeOrder))
        assertTrue(res2 is OrderScanResolution.OpenCompleteDialog)
        assertEquals("ord_77", (res2 as OrderScanResolution.OpenCompleteDialog).order.id)
    }

    @Test
    fun scanOnCompletedOrCancelledOrderIsRejected() {
        val completedOrder = makeOrder("o_done", "KM-261208-DONE1", "COMPLETED")
        val deliveredOrder = makeOrder("o_deliv", "KM-261208-DELV2", "DELIVERED")
        val cancelledOrder = makeOrder("o_canc", "KM-261208-CANC3", "CANCELLED")
        val rejectedOrder = makeOrder("o_rej", "KM-261208-REJT4", "REJECTED")
        val orders = listOf(completedOrder, deliveredOrder, cancelledOrder, rejectedOrder)

        // Exact order number on COMPLETED -> rejected
        val exactCompleted = OnlineOrderScanResolver.resolveScannedOrder("KM-261208-DONE1", orders)
        assertTrue(exactCompleted is OrderScanResolution.AlreadyCompleted)
        assertEquals("o_done", (exactCompleted as OrderScanResolution.AlreadyCompleted).order.id)

        // Suffix on COMPLETED -> rejected
        val suffixCompleted = OnlineOrderScanResolver.resolveScannedOrder("DONE1", orders)
        assertTrue(suffixCompleted is OrderScanResolution.AlreadyCompleted)

        // Suffix on DELIVERED -> rejected as completed
        val suffixDelivered = OnlineOrderScanResolver.resolveScannedOrder("DELV2", orders)
        assertTrue(suffixDelivered is OrderScanResolution.AlreadyCompleted)

        // Legacy QR payload on CANCELLED -> rejected
        val legacyCancelled = OnlineOrderScanResolver.resolveScannedOrder(
            "${OnlineOrderThermalPrinter.ONLINE_ORDER_TRACK_BASE_URL}?order=KM-261208-CANC3",
            orders
        )
        assertTrue(legacyCancelled is OrderScanResolution.AlreadyCancelled)
        assertEquals("o_canc", (legacyCancelled as OrderScanResolution.AlreadyCancelled).order.id)

        // Suffix on REJECTED -> rejected as cancelled
        val suffixRejected = OnlineOrderScanResolver.resolveScannedOrder("REJT4", orders)
        assertTrue(suffixRejected is OrderScanResolution.AlreadyCancelled)

        // Unknown token -> NotFound
        val unknown = OnlineOrderScanResolver.resolveScannedOrder("NOPE9", orders)
        assertTrue(unknown is OrderScanResolution.NotFound)
    }
}
