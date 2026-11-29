package com.example

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.util.SalesHistoryHelper
import com.example.util.SalesHistoryPaymentFilter
import com.example.util.SalesHistoryPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SalesHistoryHelperTest {

    @Test
    fun `detects suspected duplicate bills with identical amount mode customer and items within 2 minutes`() {
        val baseTime = 1_763_442_360_000L // 10:26 am
        val sale1 = Sale(
            id = "sale_1",
            datetime = baseTime,
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer"
        )
        val sale2 = Sale(
            id = "sale_2",
            datetime = baseTime + 1500L,
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer"
        )
        val sale3 = Sale(
            id = "sale_3",
            datetime = baseTime - 3_600_000L,
            totalAmount = 40.0,
            finalAmount = 40.0,
            paymentMode = "CASH",
            customerName = "shuk"
        )

        val itemsMap = mapOf(
            "sale_1" to listOf(
                SaleItem(id = "i1", saleId = "sale_1", productId = "p1", unitType = "piece", quantity = 9.0, unitPrice = 39.89)
            ),
            "sale_2" to listOf(
                SaleItem(id = "i2", saleId = "sale_2", productId = "p1", unitType = "piece", quantity = 9.0, unitPrice = 39.89)
            ),
            "sale_3" to listOf(
                SaleItem(id = "i3", saleId = "sale_3", productId = "p2", unitType = "piece", quantity = 1.0, unitPrice = 40.0)
            )
        )

        val dupes = SalesHistoryHelper.findSuspectedDuplicateSaleIds(listOf(sale1, sale2, sale3), itemsMap)
        assertTrue("sale_1" in dupes)
        assertTrue("sale_2" in dupes)
        assertFalse("sale_3" in dupes)
    }

    @Test
    fun `filters sales by week, payment mode, and product name search`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 18) // Wednesday
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val twoDaysAgo = now - 2L * 86_400_000L // Monday (same week)
        val tenDaysAgo = now - 10L * 86_400_000L // Last week

        val thisWeekCash = Sale(id = "w1", datetime = twoDaysAgo, finalAmount = 120.0, paymentMode = "CASH", customerName = "Ramesh")
        val thisWeekUpi = Sale(id = "w2", datetime = twoDaysAgo, finalAmount = 80.0, paymentMode = "UPI", customerName = "Sita")
        val oldCash = Sale(id = "old1", datetime = tenDaysAgo, finalAmount = 200.0, paymentMode = "CASH", customerName = "Ramesh")

        val itemsMap = mapOf(
            "w1" to listOf(SaleItem(id = "1", saleId = "w1", productId = "p1", productNameEn = "Amul Milk", unitType = "packet", quantity = 2.0, unitPrice = 60.0)),
            "w2" to listOf(SaleItem(id = "2", saleId = "w2", productId = "p2", productNameEn = "Biscuit", unitType = "pack", quantity = 4.0, unitPrice = 20.0)),
            "old1" to listOf(SaleItem(id = "3", saleId = "old1", productId = "p1", productNameEn = "Amul Milk", unitType = "packet", quantity = 4.0, unitPrice = 50.0))
        )

        val weekMilk = SalesHistoryHelper.filterSales(
            sales = listOf(thisWeekCash, thisWeekUpi, oldCash),
            itemsBySaleId = itemsMap,
            period = SalesHistoryPeriod.THIS_WEEK,
            paymentFilter = SalesHistoryPaymentFilter.ALL,
            searchQuery = "milk",
            nowMillis = now
        )
        assertEquals(listOf("w1"), weekMilk.map { it.id })

        val allTimeUpi = SalesHistoryHelper.filterSales(
            sales = listOf(thisWeekCash, thisWeekUpi, oldCash),
            itemsBySaleId = itemsMap,
            period = SalesHistoryPeriod.ALL_TIME,
            paymentFilter = SalesHistoryPaymentFilter.UPI,
            searchQuery = "",
            nowMillis = now
        )
        assertEquals(listOf("w2"), allTimeUpi.map { it.id })
    }
}
