package com.example

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ExpiryUtilsTest {

    private fun noonMillis(year: Int, monthOneBased: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(year, monthOneBased - 1, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun parseExpiry_handlesMultipleFormatsAndUrgency() {
        val now = noonMillis(2026, 11, 13)

        val expired = ExpiryUtils.parseExpiry("2026-11-10", thresholdDays = 30, nowMillis = now)
        assertNotNull(expired)
        assertEquals(-3, expired!!.daysRemaining)
        assertEquals(ExpiryUrgency.EXPIRED, expired.urgency)

        val today = ExpiryUtils.parseExpiry("13/11/2026", thresholdDays = 30, nowMillis = now)
        assertNotNull(today)
        assertEquals(0, today!!.daysRemaining)
        assertEquals(ExpiryUrgency.EXPIRING_SOON, today.urgency)

        val soon = ExpiryUtils.parseExpiry("01/12/2026", thresholdDays = 30, nowMillis = now)
        assertNotNull(soon)
        assertEquals(18, soon!!.daysRemaining)
        assertEquals(ExpiryUrgency.EXPIRING_SOON, soon.urgency)

        val safe = ExpiryUtils.parseExpiry("2027-06-30", thresholdDays = 30, nowMillis = now)
        assertNotNull(safe)
        assertTrue(safe!!.daysRemaining > 30)
        assertEquals(ExpiryUrgency.SAFE, safe.urgency)

        val monthYear = ExpiryUtils.parseExpiry("11/2026", thresholdDays = 30, nowMillis = now)
        assertNotNull(monthYear)
        assertEquals(17, monthYear!!.daysRemaining) // Nov 30 - Nov 13 = 17
        assertEquals(ExpiryUrgency.EXPIRING_SOON, monthYear.urgency)

        assertNull(ExpiryUtils.parseExpiry("", nowMillis = now))
        assertNull(ExpiryUtils.parseExpiry("not-a-date", nowMillis = now))
    }

    @Test
    fun collectExpiryAlerts_usesBatchesWithoutDoubleCountingAndSortsByUrgency() {
        val now = noonMillis(2026, 11, 13)

        val milk = Product(
            id = "p1",
            nameEn = "Milk",
            costPrice = 25.0,
            sellingPrice = 27.0,
            currentStock = 20.0,
            expiryDate = "2026-12-31"
        )
        val biscuit = Product(
            id = "p2",
            nameEn = "Biscuit",
            costPrice = 8.0,
            sellingPrice = 10.0,
            currentStock = 10.0,
            expiryDate = "2026-11-11"
        )
        val tea = Product(
            id = "p3",
            nameEn = "Tea",
            costPrice = 100.0,
            sellingPrice = 130.0,
            currentStock = 5.0,
            expiryDate = "2027-10-01"
        )

        // Active batches for Milk supersede product-level expiryDate
        val milkBatch1 = ProductBatch(
            id = "b1",
            productId = "p1",
            batchNumber = "B-OLD",
            expiryDate = "15/11/2026",
            quantity = 6.0,
            costPrice = 25.0
        )
        val milkBatch2 = ProductBatch(
            id = "b2",
            productId = "p1",
            batchNumber = "B-ZERO",
            expiryDate = "01/11/2026",
            quantity = 0.0, // Sold out batch should be ignored
            costPrice = 25.0
        )

        val alerts = ExpiryUtils.collectExpiryAlerts(
            products = listOf(milk, biscuit, tea),
            batches = listOf(milkBatch1, milkBatch2),
            thresholdDays = 30,
            nowMillis = now
        )

        assertEquals(3, alerts.size)
        // Sorted: EXPIRED (biscuit) -> EXPIRING_SOON (milk batch 1) -> SAFE (tea)
        assertEquals("p2", alerts[0].product.id)
        assertEquals(ExpiryUrgency.EXPIRED, alerts[0].urgency)
        assertEquals(80.0, alerts[0].costValue, 0.01)

        assertEquals("b1", alerts[1].batch?.id)
        assertEquals(ExpiryUrgency.EXPIRING_SOON, alerts[1].urgency)
        assertEquals(150.0, alerts[1].costValue, 0.01)

        assertEquals("p3", alerts[2].product.id)
        assertEquals(ExpiryUrgency.SAFE, alerts[2].urgency)
    }
}
