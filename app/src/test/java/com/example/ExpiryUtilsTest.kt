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

    @Test
    fun buildExpirySummary_excludesZeroStockFromActiveAlertsAndMovesToSoldOutTab() {
        val now = noonMillis(2026, 12, 16)

        val sandeshSoldOut = Product(
            id = "p_sandesh",
            nameEn = "Sandesh",
            nameBn = "সন্দেশ",
            costPrice = 15.0,
            sellingPrice = 20.0,
            currentStock = 0.0,
            expiryDate = "2026-12-16" // Expires today, but 0 stock!
        )
        val ladduSoldOut = Product(
            id = "p_laddu",
            nameEn = "Laddu",
            nameBn = "লাড্ডু",
            costPrice = 10.0,
            sellingPrice = 15.0,
            currentStock = 0.0,
            expiryDate = "2026-12-19" // In 3d, but 0 stock!
        )
        val breadInStock = Product(
            id = "p_bread",
            nameEn = "Bread",
            nameBn = "পাউরুটি",
            costPrice = 4.1667,
            sellingPrice = 5.0,
            currentStock = 6.0,
            expiryDate = "2026-12-17"
        )

        val activeOnly = ExpiryUtils.collectExpiryAlerts(
            products = listOf(sandeshSoldOut, ladduSoldOut, breadInStock),
            batches = emptyList(),
            thresholdDays = 30,
            nowMillis = now
        )
        assertEquals(1, activeOnly.size)
        assertEquals("p_bread", activeOnly[0].product.id)

        val summary = ExpiryUtils.buildExpirySummary(
            products = listOf(sandeshSoldOut, ladduSoldOut, breadInStock),
            batches = emptyList(),
            thresholdDays = 30,
            nowMillis = now
        )
        assertEquals(0, summary.expiredItems.size)
        assertEquals(1, summary.soonItems.size)
        assertEquals(2, summary.soldOutItems.size)
        assertTrue(summary.soldOutItems.all { it.isSoldOut && it.costValue == 0.0 })

        // In-stock badge helper ignores 0-stock items
        assertNull(ExpiryUtils.getProductExpiryBadge(sandeshSoldOut, emptyList(), nowMillis = now))
        assertNotNull(ExpiryUtils.getProductExpiryBadge(breadInStock, emptyList(), nowMillis = now))
    }

    @Test
    fun fefoDeduction_consumesEarliestExpiringBatchesFirstAndSupportsTargetBatch() {
        val now = noonMillis(2026, 12, 16)
        val bOld = ProductBatch(
            id = "b_old",
            productId = "p1",
            batchNumber = "B1",
            expiryDate = "2026-12-14", // Expired
            quantity = 4.0,
            costPrice = 10.0
        )
        val bMid = ProductBatch(
            id = "b_mid",
            productId = "p1",
            batchNumber = "B2",
            expiryDate = "2026-12-20", // Soon
            quantity = 5.0,
            costPrice = 10.0
        )
        val bFresh = ProductBatch(
            id = "b_fresh",
            productId = "p1",
            batchNumber = "B3",
            expiryDate = "2027-02-01", // Safe
            quantity = 10.0,
            costPrice = 10.0
        )

        // 1. Standard FEFO sale of 6 units -> exhausts b_old (4) + takes 2 from b_mid (leaving 3)
        val saleRes = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
            batches = listOf(bFresh, bMid, bOld),
            deductQty = 6.0,
            nowMillis = now
        )
        assertEquals(0.0, saleRes.remainingUndeductedQty, 0.001)
        assertEquals(2, saleRes.updatedBatches.size)
        assertEquals(0.0, saleRes.updatedBatches.first { it.id == "b_old" }.quantity, 0.001)
        assertEquals(3.0, saleRes.updatedBatches.first { it.id == "b_mid" }.quantity, 0.001)
        assertTrue(saleRes.updatedBatches.all { it.needsSync })
        assertEquals("2026-12-20", saleRes.nextActiveExpiryDate)

        // 2. Targeted batch write-off of 3 units from b_mid specifically
        val targetRes = com.example.util.ExpiryBatchFefoEngine.deductFromBatches(
            batches = listOf(bFresh, bMid, bOld),
            deductQty = 3.0,
            targetBatchId = "b_mid",
            nowMillis = now
        )
        assertEquals(1, targetRes.updatedBatches.size)
        assertEquals("b_mid", targetRes.updatedBatches[0].id)
        assertEquals(2.0, targetRes.updatedBatches[0].quantity, 0.001)
    }

    @Test
    fun stuckBatchReconcilePlan_trimsLegacyGhostBatchesFefoAndSyncsProductExpiry() {
        val now = noonMillis(2026, 12, 16)
        val bread = Product(
            id = "p_bread",
            nameEn = "Bread",
            currentStock = 4.0, // Only 4 left after past POS sales
            costPrice = 20.0,
            expiryDate = "2026-12-10"
        )
        val ghostOldBatch = ProductBatch(
            id = "b_ghost",
            productId = "p_bread",
            batchNumber = "B-OLD",
            expiryDate = "2026-12-10", // Stuck at 6 even though sold
            quantity = 6.0,
            costPrice = 20.0
        )
        val freshBatch = ProductBatch(
            id = "b_fresh",
            productId = "p_bread",
            batchNumber = "B-NEW",
            expiryDate = "2026-12-28",
            quantity = 4.0,
            costPrice = 20.0
        )

        val plan = com.example.util.ExpiryBatchFefoEngine.buildStuckBatchReconcilePlan(
            products = listOf(bread),
            allBatches = listOf(ghostOldBatch, freshBatch),
            nowMillis = now
        )

        assertTrue(plan.hasDrift)
        assertEquals(1, plan.driftedProducts.size)
        assertEquals(6.0, plan.driftedProducts[0].excessBatchQty, 0.001)
        assertEquals(1, plan.batchesToUpdate.size)
        assertEquals("b_ghost", plan.batchesToUpdate[0].id)
        assertEquals(0.0, plan.batchesToUpdate[0].quantity, 0.001)
        assertEquals(1, plan.productsToUpdate.size)
        assertEquals("2026-12-28", plan.productsToUpdate[0].expiryDate)
    }

    @Test
    fun buildExpiryReportText_andRelativeIsoDate_workCorrectly() {
        val now = noonMillis(2026, 12, 16)
        assertEquals("2026-12-23", ExpiryUtils.computeRelativeIsoDate(daysToAdd = 7, nowMillis = now))
        assertEquals("2027-03-16", ExpiryUtils.computeRelativeIsoDate(monthsToAdd = 3, nowMillis = now))

        val expiredMilk = Product(
            id = "p_milk",
            nameEn = "Milk",
            nameBn = "দুধ",
            costPrice = 30.0,
            sellingPrice = 35.0,
            currentStock = 2.0,
            expiryDate = "2026-12-14"
        )
        val summary = ExpiryUtils.buildExpirySummary(
            products = listOf(expiredMilk),
            batches = emptyList(),
            thresholdDays = 30,
            nowMillis = now
        )

        val enReport = ExpiryUtils.buildExpiryReportText("Kali Mata Store", summary, 30, isBn = false, nowMillis = now)
        assertTrue(enReport.contains("Kali Mata Store"))
        assertTrue(enReport.contains("Milk"))
        assertTrue(enReport.contains("60.00"))

        val bnReport = ExpiryUtils.buildExpiryReportText("Kali Mata Store", summary, 30, isBn = true, nowMillis = now)
        assertTrue(bnReport.contains("মেয়াদ সতর্কতা রিপোর্ট"))
        assertTrue(bnReport.contains("দুধ"))
    }
}
